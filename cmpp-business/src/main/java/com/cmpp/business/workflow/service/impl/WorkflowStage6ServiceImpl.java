package com.cmpp.business.workflow.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.form.mapper.FormDefMapper;
import com.cmpp.business.workflow.dto.StartInstanceRequest;
import com.cmpp.business.workflow.entity.WfLegacyArchive;
import com.cmpp.business.workflow.entity.WfLegacyProcessDef;
import com.cmpp.business.workflow.entity.WfLegacyScheduleTask;
import com.cmpp.business.workflow.entity.WfLegacySystemTask;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.mapper.WfLegacyArchiveMapper;
import com.cmpp.business.workflow.mapper.WfLegacyProcessDefMapper;
import com.cmpp.business.workflow.mapper.WfLegacyScheduleTaskMapper;
import com.cmpp.business.workflow.mapper.WfLegacySystemTaskMapper;
import com.cmpp.business.workflow.mapper.WfProcessExtMapper;
import com.cmpp.business.workflow.service.WorkflowService;
import com.cmpp.business.workflow.service.WorkflowStage6Service;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流阶段6 服务实现: 旧工作流历史迁移 + 定义生命周期 + 绑定表单发起
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 旧库事实(只读盘点): cmpp_wf_process_context 0 行(无在途实例); cmpp_task 为定时调度、
 * cmpp_systask 为后台异步任务, 均非人工审批实例, 故阶段6 做只读归档而非伪造 Flowable 实例。
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowStage6ServiceImpl implements WorkflowStage6Service {

    private final RepositoryService repositoryService;
    private final WorkflowService workflowService;
    private final WfProcessExtMapper processExtMapper;
    private final WfLegacyProcessDefMapper legacyDefMapper;
    private final WfLegacyScheduleTaskMapper scheduleMapper;
    private final WfLegacySystemTaskMapper systemTaskMapper;
    private final WfLegacyArchiveMapper archiveMapper;
    private final FormDataMapper formDataMapper;
    private final FormDefMapper formDefMapper;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // ==================== 旧流程定义导入 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLegacyDefs(boolean deploy, List<Map<String, Object>> items) {
        int created = 0, updated = 0, deployed = 0, skipped = 0;
        List<String> failed = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> it : items) {
                Integer legacyId = intVal(it.get("legacyId"));
                if (legacyId == null) {
                    failed.add("缺少 legacyId");
                    continue;
                }
                try {
                    WfLegacyProcessDef d = legacyDefMapper.selectOne(new LambdaQueryWrapper<WfLegacyProcessDef>()
                            .eq(WfLegacyProcessDef::getLegacyId, legacyId).last("limit 1"));
                    boolean isNew = d == null;
                    if (isNew) {
                        d = new WfLegacyProcessDef();
                        d.setLegacyId(legacyId);
                        d.setImportTime(LocalDateTime.now());
                    }
                    d.setProcessName(str(it, "processName"));
                    d.setProcessTitle(str(it, "processTitle"));
                    d.setProcessDesc(str(it, "processDesc"));
                    d.setCreator(str(it, "creator"));
                    d.setCreateTime(parseTime(it.get("createTime")));
                    d.setRecentModifyTime(parseTime(it.get("recentModifyTime")));
                    d.setNodeId(intVal(it.get("nodeId")));
                    d.setStatus(intVal(it.get("status")));
                    d.setAuthPath(str(it, "authPath"));
                    d.setRawJson(toJson(it.get("rawJson")));
                    d.setMigratedKey(str(it, "migratedKey"));
                    if (isNew) {
                        legacyDefMapper.insert(d);
                        created++;
                    } else {
                        legacyDefMapper.updateById(d);
                        updated++;
                    }

                    // 可选: 部署迁移后的 BPMN(已部署过则幂等跳过, 避免重复版本)
                    String xml = str(it, "bpmnXml");
                    if (deploy && xml != null && !xml.isBlank()) {
                        if (d.getDeployed() != null && d.getDeployed() == 1 && d.getProcessDefId() != null) {
                            skipped++;
                        } else {
                            String key = d.getMigratedKey() != null && !d.getMigratedKey().isBlank()
                                    ? d.getMigratedKey() : "migrated_wf_" + legacyId;
                            Deployment dep = repositoryService.createDeployment()
                                    .name(d.getProcessName() != null ? d.getProcessName() : key)
                                    .addString(key + ".bpmn20.xml", xml)
                                    .deploy();
                            ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                                    .deploymentId(dep.getId()).singleResult();
                            d.setDeployId(dep.getId());
                            d.setProcessDefId(pd.getId());
                            d.setDeployed(1);
                            legacyDefMapper.updateById(d);
                            upsertExtFromLegacy(pd, d);
                            deployed++;
                        }
                    }
                } catch (Exception e) {
                    log.warn("[阶段6] 旧流程定义导入失败 legacyId={}: {}", legacyId, e.getMessage());
                    failed.add(legacyId + ":" + e.getMessage());
                }
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", items == null ? 0 : items.size());
        r.put("created", created);
        r.put("updated", updated);
        r.put("deployed", deployed);
        r.put("skipped", skipped);
        r.put("failed", failed);
        return r;
    }

    /** 部署成功后写/更新 wf_process_ext, 来源标记 legacy, 保留已绑定表单 */
    private void upsertExtFromLegacy(ProcessDefinition pd, WfLegacyProcessDef d) {
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, pd.getKey()).last("limit 1"));
        boolean isNew = ext == null;
        if (isNew) {
            ext = new WfProcessExt();
            ext.setProcessKey(pd.getKey());
            ext.setStatus(1);
            ext.setSource("legacy");
        }
        ext.setProcessDefId(pd.getId());
        ext.setProcessName(d.getProcessName() != null ? d.getProcessName() : pd.getName());
        ext.setVersion(pd.getVersion());
        ext.setDeployId(pd.getDeploymentId());
        ext.setLegacyDefId(d.getLegacyId());
        ext.setLegacyNodeId(d.getNodeId());
        if (isNew) {
            processExtMapper.insert(ext);
        } else {
            processExtMapper.updateById(ext);
        }
    }

    // ==================== 旧调度/系统任务归档 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importScheduleTasks(List<Map<String, Object>> items) {
        int created = 0, updated = 0;
        List<String> failed = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> it : items) {
                Integer legacyId = intVal(it.get("legacyId"));
                if (legacyId == null) {
                    failed.add("缺少 legacyId");
                    continue;
                }
                try {
                    WfLegacyScheduleTask t = scheduleMapper.selectOne(new LambdaQueryWrapper<WfLegacyScheduleTask>()
                            .eq(WfLegacyScheduleTask::getLegacyId, legacyId).last("limit 1"));
                    boolean isNew = t == null;
                    if (isNew) {
                        t = new WfLegacyScheduleTask();
                        t.setLegacyId(legacyId);
                        t.setImportTime(LocalDateTime.now());
                    }
                    t.setTaskName(str(it, "taskName"));
                    t.setTaskGroup(str(it, "taskGroup"));
                    t.setStartTime(parseTime(it.get("startTime")));
                    t.setEndTime(parseTime(it.get("endTime")));
                    t.setNextFireTime(parseTime(it.get("nextFireTime")));
                    t.setRepeatCount(intVal(it.get("repeatCount")));
                    t.setRunCount(intVal(it.get("runCount")));
                    t.setRepeatInterval(intVal(it.get("repeatInterval")));
                    t.setExp(str(it, "exp"));
                    t.setStatus(intVal(it.get("status")));
                    t.setScript(str(it, "script"));
                    t.setType(intVal(it.get("type")));
                    t.setNodeId(intVal(it.get("nodeId")));
                    t.setCreator(str(it, "creator"));
                    t.setLastModifyTime(parseTime(it.get("lastModifyTime")));
                    if (isNew) {
                        scheduleMapper.insert(t);
                        created++;
                    } else {
                        scheduleMapper.updateById(t);
                        updated++;
                    }
                } catch (Exception e) {
                    failed.add(legacyId + ":" + e.getMessage());
                }
            }
        }
        return summary(items, created, updated, failed);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importSystemTasks(List<Map<String, Object>> items) {
        int created = 0, updated = 0;
        List<String> failed = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> it : items) {
                Integer legacyId = intVal(it.get("legacyId"));
                if (legacyId == null) {
                    failed.add("缺少 legacyId");
                    continue;
                }
                try {
                    WfLegacySystemTask t = systemTaskMapper.selectOne(new LambdaQueryWrapper<WfLegacySystemTask>()
                            .eq(WfLegacySystemTask::getLegacyId, legacyId).last("limit 1"));
                    boolean isNew = t == null;
                    if (isNew) {
                        t = new WfLegacySystemTask();
                        t.setLegacyId(legacyId);
                        t.setImportTime(LocalDateTime.now());
                    }
                    t.setTaskName(str(it, "taskName"));
                    t.setData(toJson(it.get("data")));
                    t.setAction(intVal(it.get("action")));
                    t.setStatus(intVal(it.get("status")));
                    t.setRemark(str(it, "remark"));
                    t.setCreateTime(parseTime(it.get("createTime")));
                    t.setStartTime(parseTime(it.get("startTime")));
                    t.setEndTime(parseTime(it.get("endTime")));
                    t.setCreator(str(it, "creator"));
                    t.setFormId(intVal(it.get("formId")));
                    if (isNew) {
                        systemTaskMapper.insert(t);
                        created++;
                    } else {
                        systemTaskMapper.updateById(t);
                        updated++;
                    }
                } catch (Exception e) {
                    failed.add(legacyId + ":" + e.getMessage());
                }
            }
        }
        return summary(items, created, updated, failed);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importArchives(List<Map<String, Object>> items) {
        int created = 0, updated = 0;
        List<String> failed = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> it : items) {
                String table = str(it, "legacyTable");
                String legacyId = str(it, "legacyId");
                if (table == null || legacyId == null) {
                    failed.add("缺少 legacyTable/legacyId");
                    continue;
                }
                try {
                    WfLegacyArchive a = archiveMapper.selectOne(new LambdaQueryWrapper<WfLegacyArchive>()
                            .eq(WfLegacyArchive::getLegacyTable, table)
                            .eq(WfLegacyArchive::getLegacyId, legacyId).last("limit 1"));
                    boolean isNew = a == null;
                    if (isNew) {
                        a = new WfLegacyArchive();
                        a.setLegacyTable(table);
                        a.setLegacyId(legacyId);
                        a.setImportTime(LocalDateTime.now());
                    }
                    a.setPayloadJson(toJson(it.get("payloadJson")));
                    if (isNew) {
                        archiveMapper.insert(a);
                        created++;
                    } else {
                        archiveMapper.updateById(a);
                        updated++;
                    }
                } catch (Exception e) {
                    failed.add(table + "/" + legacyId + ":" + e.getMessage());
                }
            }
        }
        return summary(items, created, updated, failed);
    }

    // ==================== 归档分页查询 ====================

    @Override
    public PageResult<WfLegacyProcessDef> pageLegacyDefs(long pageNum, long pageSize, String keyword, Integer status) {
        Page<WfLegacyProcessDef> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<WfLegacyProcessDef> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(WfLegacyProcessDef::getProcessName, keyword)
                    .or().like(WfLegacyProcessDef::getProcessTitle, keyword)
                    .or().like(WfLegacyProcessDef::getCreator, keyword));
        }
        if (status != null) {
            qw.eq(WfLegacyProcessDef::getStatus, status);
        }
        qw.orderByDesc(WfLegacyProcessDef::getLegacyId);
        return PageResult.of(legacyDefMapper.selectPage(page, qw));
    }

    @Override
    public PageResult<WfLegacyScheduleTask> pageScheduleTasks(long pageNum, long pageSize, String keyword, Integer status) {
        Page<WfLegacyScheduleTask> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<WfLegacyScheduleTask> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(WfLegacyScheduleTask::getTaskName, keyword)
                    .or().like(WfLegacyScheduleTask::getTaskGroup, keyword));
        }
        if (status != null) {
            qw.eq(WfLegacyScheduleTask::getStatus, status);
        }
        qw.orderByDesc(WfLegacyScheduleTask::getLegacyId);
        return PageResult.of(scheduleMapper.selectPage(page, qw));
    }

    @Override
    public PageResult<WfLegacySystemTask> pageSystemTasks(long pageNum, long pageSize, String keyword, Integer status) {
        Page<WfLegacySystemTask> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<WfLegacySystemTask> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.like(WfLegacySystemTask::getTaskName, keyword);
        }
        if (status != null) {
            qw.eq(WfLegacySystemTask::getStatus, status);
        }
        qw.orderByDesc(WfLegacySystemTask::getLegacyId);
        return PageResult.of(systemTaskMapper.selectPage(page, qw));
    }

    @Override
    public PageResult<WfLegacyArchive> pageArchives(String legacyTable, long pageNum, long pageSize) {
        Page<WfLegacyArchive> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<WfLegacyArchive> qw = new LambdaQueryWrapper<>();
        if (legacyTable != null && !legacyTable.isBlank()) {
            qw.eq(WfLegacyArchive::getLegacyTable, legacyTable);
        }
        qw.orderByDesc(WfLegacyArchive::getId);
        return PageResult.of(archiveMapper.selectPage(page, qw));
    }

    // ==================== 定义生命周期 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WfProcessExt suspendDefinition(String processKey) {
        ProcessDefinition pd = latestByKey(processKey);
        repositoryService.suspendProcessDefinitionByKey(processKey, true, null);
        return updateExtStatus(processKey, 0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WfProcessExt activateDefinition(String processKey) {
        latestByKey(processKey);
        repositoryService.activateProcessDefinitionByKey(processKey, true, null);
        return updateExtStatus(processKey, 1);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDefinition(String processDefinitionId, boolean cascade) {
        ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                .processDefinitionId(processDefinitionId).singleResult();
        if (pd == null) {
            throw new BusinessException(ResultCode.WF_DEFINITION_NOT_FOUND);
        }
        try {
            repositoryService.deleteDeployment(pd.getDeploymentId(), cascade);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.WF_DEPLOY_FAILED,
                    "删除失败(可能存在运行中实例, 可加 cascade=true): " + e.getMessage());
        }
    }

    private ProcessDefinition latestByKey(String key) {
        ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(key).latestVersion().singleResult();
        if (pd == null) {
            throw new BusinessException(ResultCode.WF_DEFINITION_NOT_FOUND);
        }
        return pd;
    }

    private WfProcessExt updateExtStatus(String key, int status) {
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, key).last("limit 1"));
        if (ext != null) {
            ext.setStatus(status);
            processExtMapper.updateById(ext);
        }
        return ext;
    }

    // ==================== 绑定表单发起 ====================

    @Override
    public String startByFormData(Long formDataId, String title) {
        if (formDataId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "formDataId 不能为空");
        }
        FormData formData = formDataMapper.selectById(formDataId);
        if (formData == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "表单数据不存在: " + formDataId);
        }
        Long formId = formData.getFormId();
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getFormId, formId)
                .eq(WfProcessExt::getStatus, 1)
                .orderByDesc(WfProcessExt::getId).last("limit 1"));
        if (ext == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该表单未绑定启用的流程定义, 请先在流程设计器绑定表单");
        }
        StartInstanceRequest req = new StartInstanceRequest();
        req.setProcessKey(ext.getProcessKey());
        req.setBusinessKey(String.valueOf(formDataId));
        req.setFormId(formId);
        req.setTitle(title != null && !title.isBlank() ? title : ext.getProcessName() + "-表单数据" + formDataId);
        return workflowService.startInstance(req);
    }

    @Override
    public Map<String, Object> instanceDetailWithForm(String processInstanceId) {
        Map<String, Object> detail = workflowService.instanceDetail(processInstanceId);
        Object bk = detail.get("businessKey");
        if (bk != null && bk.toString().matches("\\d+")) {
            FormData formData = formDataMapper.selectById(Long.parseLong(bk.toString()));
            if (formData != null) {
                Map<String, Object> fm = new LinkedHashMap<>();
                fm.put("formDataId", formData.getId());
                fm.put("formId", formData.getFormId());
                fm.put("status", formData.getStatus());
                fm.put("dataJson", formData.getDataJson());
                FormDef def = formDefMapper.selectById(formData.getFormId());
                if (def != null) {
                    fm.put("formCode", def.getFormCode());
                    fm.put("formName", def.getFormName());
                }
                detail.put("formData", fm);
            }
        }
        return detail;
    }

    // ==================== 工具 ====================

    private Map<String, Object> summary(List<Map<String, Object>> items, int created, int updated, List<String> failed) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", items == null ? 0 : items.size());
        r.put("created", created);
        r.put("updated", updated);
        r.put("failed", failed);
        return r;
    }

    private String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? null : String.valueOf(v);
    }

    private Integer intVal(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        String s = String.valueOf(v).trim();
        if (s.isBlank()) {
            return null;
        }
        try {
            return (int) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private LocalDateTime parseTime(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (v instanceof java.util.Date d) {
            return d.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        }
        String s = String.valueOf(v).trim().replace('T', ' ');
        if (s.isEmpty()) {
            return null;
        }
        try {
            if (s.length() == 10) {
                return LocalDateTime.parse(s + " 00:00:00", DT);
            }
            if (s.length() >= 19) {
                return LocalDateTime.parse(s.substring(0, 19), DT);
            }
            return LocalDateTime.parse(s, DT);
        } catch (Exception e) {
            log.debug("[阶段6] 时间解析失败: {}", s);
            return null;
        }
    }

    private String toJson(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof String s) {
            return s;
        }
        try {
            return JSON.writeValueAsString(v);
        } catch (Exception e) {
            return String.valueOf(v);
        }
    }
}
