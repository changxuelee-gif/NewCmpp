package com.cmpp.business.workflow.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.workflow.dto.CompleteTaskRequest;
import com.cmpp.business.workflow.dto.StartInstanceRequest;
import com.cmpp.business.workflow.entity.WfApprovalRecord;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.mapper.WfApprovalRecordMapper;
import com.cmpp.business.workflow.mapper.WfInstancePageMapper;
import com.cmpp.business.workflow.mapper.WfProcessExtMapper;
import com.cmpp.business.workflow.service.WorkflowService;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.job.api.Job;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 审核工作流服务实现 (阶段2, Flowable 7)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 设计要点:
 * 1) Flowable 负责流程引擎(ACT_* 表), wf_process_ext/wf_approval_record 存 CMPP 业务扩展;
 * 2) userTask 办理人 assignee=${assignee}, 启动时写入当前 Sa-Token 登录 ID, 待办按登录人查询;
 * 3) 审批通过/驳回后若流程结束且 businessKey 为表单数据 ID, 回写 form_data.status(2通过/3驳回),
 *    形成「表单提交 -> 审批 -> 状态回写」闭环;
 * 4) 演示环境单用户(admin)两级审批, 后续可扩展候选组/会签/条件分支(方案 4.3)。
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowServiceImpl implements WorkflowService {

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    /** 阶段14c: 失败作业(DeadLetterJob)重试 */
    private final ManagementService managementService;
    private final WfProcessExtMapper processExtMapper;
    private final WfApprovalRecordMapper approvalRecordMapper;
    /** 阶段14h: 实例监控分页 SQL 下推 Mapper(筛选/计数/当前页 ID) */
    private final WfInstancePageMapper instancePageMapper;
    private final FormDataMapper formDataMapper;
    private final JdbcTemplate jdbcTemplate;
    /** 阶段14e: 节点(类租户)数据隔离助手(会话快照 + 灰度开关, 复用阶段9b-6b-2a) */
    private final DataScopeHelper dataScopeHelper;

    /** 演示流程 key(与 classpath:/processes/employee-approval.bpmn20.xml 一致) */
    private static final String DEMO_PROCESS_KEY = "employee_approval";

    // ==================== 流程定义 ====================

    @Override
    public PageResult<WfProcessExt> pageDefinitions(long pageNum, long pageSize, String keyword, Long nodeId) {
        // 阶段14f: 显式 nodeId 越权始终拦截(与运行时实例分页一致)
        dataScopeHelper.checkNodeAccessible(nodeId);
        Page<WfProcessExt> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<WfProcessExt> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            // 嵌套 and 包裹 OR, 避免 keyword 的 OR 与后续 data_scope AND 优先级错乱
            String kw = keyword.trim();
            qw.and(w -> w.like(WfProcessExt::getProcessName, kw).or().like(WfProcessExt::getProcessKey, kw));
        }
        // 阶段14f: 开关开启且非 admin 时按 node_id/create_by 追加 data_scope 行级过滤
        dataScopeHelper.applyDataScope(qw, nodeId, "node_id", "create_by");
        qw.orderByDesc(WfProcessExt::getId);
        processExtMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    @Override
    public List<WfProcessExt> listDefinitions() {
        LambdaQueryWrapper<WfProcessExt> qw = new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getStatus, 1);
        // 阶段14f: 发起下拉同样受 data_scope 行级过滤(开关关/admin 直接放行, 不影响历史)
        dataScopeHelper.applyDataScope(qw, null, "node_id", "create_by");
        qw.orderByDesc(WfProcessExt::getId);
        return processExtMapper.selectList(qw);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WfProcessExt deployDefinition(String name, String key, String xml) {
        if (xml == null || xml.isBlank()) {
            throw new BusinessException(ResultCode.WF_DEPLOY_FAILED, "BPMN XML 不能为空");
        }
        try {
            Deployment deployment = repositoryService.createDeployment()
                    .name(name)
                    .addString(key + ".bpmn20.xml", xml)
                    .deploy();
            ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                    .deploymentId(deployment.getId()).singleResult();
            return upsertExt(pd, name, null, null);
        } catch (Exception e) {
            log.error("流程部署失败 key={}", key, e);
            throw new BusinessException(ResultCode.WF_DEPLOY_FAILED, e.getMessage());
        }
    }

    @Override
    public String getDefinitionXml(String processDefinitionId) {
        if (processDefinitionId == null || processDefinitionId.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "processDefinitionId 不能为空");
        }
        ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                .processDefinitionId(processDefinitionId).singleResult();
        if (pd == null) {
            throw new BusinessException(ResultCode.WF_DEFINITION_NOT_FOUND);
        }
        // 阶段14f: 设计器 XML 回显做节点资源级授权校验(开关开且非 admin, 防改 pdId 越权读取)
        assertDefinitionNodeAccessible(pd.getId());
        // 从部署资源中读取 BPMN XML(资源名通常为 {key}.bpmn20.xml)
        try (java.io.InputStream in = repositoryService.getProcessModel(processDefinitionId)) {
            if (in == null) {
                // 兜底: 按 deploymentId + 资源名读取
                List<String> names = repositoryService.getDeploymentResourceNames(pd.getDeploymentId());
                String xmlName = names.stream()
                        .filter(n -> n.endsWith(".bpmn20.xml") || n.endsWith(".bpmn"))
                        .findFirst().orElse(null);
                if (xmlName == null) {
                    throw new BusinessException(ResultCode.WF_DEFINITION_NOT_FOUND, "未找到流程 XML 资源");
                }
                try (java.io.InputStream in2 = repositoryService.getResourceAsStream(pd.getDeploymentId(), xmlName)) {
                    return new String(in2.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("读取流程 XML 失败 pdId={}", processDefinitionId, e);
            throw new BusinessException(ResultCode.WF_DEPLOY_FAILED, "读取流程 XML 失败: " + e.getMessage());
        }
    }

    // ==================== 版本历史 / 回滚 / 绑定表单 (阶段3 设计器增强, licx 2026-12) ====================

    @Override
    public List<Map<String, Object>> listVersions(String processKey) {
        if (processKey == null || processKey.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "processKey 不能为空");
        }
        // 阶段14f: 版本历史按 key 对应扩展的节点做资源级授权校验
        assertDefinitionKeyAccessible(processKey);
        List<ProcessDefinition> pds = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .orderByProcessDefinitionVersion().desc()
                .list();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ProcessDefinition pd : pds) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("processDefinitionId", pd.getId());
            row.put("version", pd.getVersion());
            row.put("deploymentId", pd.getDeploymentId());
            row.put("name", pd.getName());
            row.put("key", pd.getKey());
            row.put("suspensionState", pd.isSuspended() ? "SUSPENDED" : "ACTIVE");
            Deployment dep = repositoryService.createDeploymentQuery()
                    .deploymentId(pd.getDeploymentId()).singleResult();
            row.put("deploymentTime", dep == null ? null : toLocalDateTime(dep.getDeploymentTime()));
            rows.add(row);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WfProcessExt rollbackVersion(String processKey, int version) {
        if (processKey == null || processKey.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "processKey 不能为空");
        }
        // 1. 定位目标历史版本
        ProcessDefinition target = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .processDefinitionVersion(version)
                .singleResult();
        if (target == null) {
            throw new BusinessException(ResultCode.WF_DEFINITION_NOT_FOUND, "版本 v" + version + " 不存在");
        }
        // 阶段14f: 回滚属设计时写操作, 先做节点资源级授权校验(功能权限 workflow:def:rollback 已收口, 此为纵深防御)
        assertDefinitionKeyAccessible(processKey);
        // 2. 读取该版本原始 BPMN XML(含 BPMNDI)
        String xml = getDefinitionXml(target.getId());
        WfProcessExt exist = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, processKey).last("limit 1"));
        String displayName = (exist != null && exist.getProcessName() != null && !exist.getProcessName().isBlank())
                ? exist.getProcessName() : target.getName();
        try {
            // 3. 以旧 XML 重新部署为同 key 的最新版本(Flowable 不支持原地改版本, 重部署是标准可审计回滚)
            Deployment deployment = repositoryService.createDeployment()
                    .name(displayName + "(回滚v" + version + ")")
                    .addString(processKey + ".bpmn20.xml", xml)
                    .deploy();
            ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                    .deploymentId(deployment.getId()).singleResult();
            // upsertExt 更新已有 ext 时不会覆盖 formId/nodeId, 绑定关系保留
            return upsertExt(pd, displayName, null, null);
        } catch (Exception e) {
            log.error("流程版本回滚失败 key={} version={}", processKey, version, e);
            throw new BusinessException(ResultCode.WF_DEPLOY_FAILED, "回滚部署失败: " + e.getMessage());
        }
    }

    @Override
    public WfProcessExt bindForm(String processKey, Long formId, Long nodeId) {
        if (processKey == null || processKey.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "processKey 不能为空");
        }
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, processKey).last("limit 1"));
        if (ext == null) {
            throw new BusinessException(ResultCode.WF_DEFINITION_NOT_FOUND, "流程定义扩展不存在, 请先部署流程");
        }
        // 阶段14f: 节点绑定显式越权始终拦截(目标 nodeId 必须在授权集); 仅改表单(nodeId 为空)时校验流程现有节点归属
        if (nodeId != null) {
            dataScopeHelper.checkNodeAccessible(nodeId);
        } else {
            assertDefinitionNodeAccessible(ext.getProcessDefId());
        }
        // 显式 UpdateWrapper: formId 即使为 null 也写入(解绑); updateById 默认 NOT_NULL 策略会忽略 null
        LambdaUpdateWrapper<WfProcessExt> uw = new LambdaUpdateWrapper<>();
        uw.eq(WfProcessExt::getId, ext.getId())
                .set(WfProcessExt::getFormId, formId);
        if (nodeId != null) {
            uw.set(WfProcessExt::getNodeId, nodeId);
        }
        processExtMapper.update(null, uw);
        ext.setFormId(formId);
        if (nodeId != null) {
            ext.setNodeId(nodeId);
        }
        return ext;
    }

    /** 部署后按 processDefinition 写/更新业务扩展 */
    private WfProcessExt upsertExt(ProcessDefinition pd, String name, Long formId, Long nodeId) {
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, pd.getKey())
                .last("limit 1"));
        if (ext == null) {
            ext = new WfProcessExt();
            ext.setProcessKey(pd.getKey());
            ext.setStatus(1);
            ext.setFormId(formId);
            ext.setNodeId(nodeId);
        }
        ext.setProcessDefId(pd.getId());
        ext.setProcessName(name != null ? name : pd.getName());
        ext.setVersion(pd.getVersion());
        ext.setDeployId(pd.getDeploymentId());
        if (ext.getId() == null) {
            processExtMapper.insert(ext);
        } else {
            processExtMapper.updateById(ext);
        }
        return ext;
    }

    // ==================== 发起实例 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String startInstance(StartInstanceRequest req) {
        if (req.getProcessKey() == null || req.getProcessKey().isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "processKey 不能为空");
        }
        String loginId = currentLoginId();
        Map<String, Object> vars = req.getVariables() != null ? new HashMap<>(req.getVariables()) : new HashMap<>();
        // 办理人对齐 Sa-Token 登录 ID(BPMN 中 assignee=${assignee})
        vars.put("assignee", loginId);
        if (req.getFormId() != null) {
            vars.put("formId", req.getFormId());
        }
        // 阶段14e: 解析流程定义所属节点(类租户), 非 admin 发起未授权节点流程由 DataScopeHelper 拦截;
        // 节点 ID 写入流程变量, 使 Flowable 实例自带节点归属(对齐旧"流程按节点部署、实例带 nodeId")。
        Long defNodeId = resolveStartNodeId(req.getProcessKey());
        if (defNodeId != null) {
            dataScopeHelper.checkNodeAccessible(defNodeId);
            vars.put("nodeId", String.valueOf(defNodeId));
        } else if (dataScopeHelper.isIsolationEnabled() && !dataScopeHelper.isAdmin()) {
            throw new BusinessException(ResultCode.FORBIDDEN, "流程未绑定节点, 节点隔离开启时非管理员不可发起");
        }
        try {
            ProcessInstance pi = runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey(req.getProcessKey())
                    .businessKey(req.getBusinessKey())
                    .variables(vars)
                    .name(req.getTitle() != null ? req.getTitle() : req.getProcessKey())
                    .start();
            return pi.getId();
        } catch (Exception e) {
            log.error("发起流程失败 key={} businessKey={}", req.getProcessKey(), req.getBusinessKey(), e);
            throw new BusinessException(ResultCode.WF_INSTANCE_NOT_FOUND, "发起流程失败: " + e.getMessage());
        }
    }

    // ==================== 待办 / 已办 ====================

    @Override
    public List<Map<String, Object>> todoTasks() {
        String loginId = currentLoginId();
        List<Task> tasks = taskService.createTaskQuery()
                .taskAssignee(loginId)
                .orderByTaskCreateTime().desc()
                .list();
        List<Map<String, Object>> result = new ArrayList<>();
        // 阶段14e: 开关开启且非 admin 时, 待办按 scope=2 当前节点做行级过滤(assignee 已天然按人隔离; scope=3 本人无需额外过滤)
        Map<String, Long> nodeCache = new HashMap<>();
        for (Task t : tasks) {
            if (!taskNodeVisible(t.getProcessDefinitionId(), nodeCache)) {
                continue;
            }
            Map<String, Object> row = baseTaskRow(t.getId(), t.getName(), t.getProcessInstanceId(),
                    t.getProcessDefinitionId(), t.getCreateTime(), t.getAssignee());
            row.put("businessKey", businessKeyOf(t.getProcessInstanceId()));
            row.put("taskDefinitionKey", t.getTaskDefinitionKey());
            result.add(row);
        }
        return result;
    }

    @Override
    public List<Map<String, Object>> doneTasks() {
        String loginId = currentLoginId();
        List<HistoricTaskInstance> tasks = historyService.createHistoricTaskInstanceQuery()
                .taskAssignee(loginId)
                .finished()
                .orderByHistoricTaskInstanceEndTime().desc()
                .list();
        List<Map<String, Object>> result = new ArrayList<>();
        // 阶段14e: 已办同样按 scope=2 当前节点行级过滤(开关开启且非 admin)
        Map<String, Long> nodeCache = new HashMap<>();
        for (HistoricTaskInstance t : tasks) {
            if (!taskNodeVisible(t.getProcessDefinitionId(), nodeCache)) {
                continue;
            }
            Map<String, Object> row = baseTaskRow(t.getId(), t.getName(), t.getProcessInstanceId(),
                    t.getProcessDefinitionId(), t.getCreateTime(), t.getAssignee());
            row.put("endTime", t.getEndTime());
            row.put("businessKey", businessKeyOf(t.getProcessInstanceId()));
            result.add(row);
        }
        return result;
    }

    private Map<String, Object> baseTaskRow(String taskId, String name, String piId, String pdId,
                                            Date createTime, String assignee) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", taskId);
        row.put("taskName", name);
        row.put("processInstanceId", piId);
        row.put("processDefinitionId", pdId);
        row.put("createTime", createTime == null ? null : toLocalDateTime(createTime));
        row.put("assignee", assignee);
        return row;
    }

    private String businessKeyOf(String processInstanceId) {
        if (processInstanceId == null) {
            return null;
        }
        ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (pi != null) {
            return pi.getBusinessKey();
        }
        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        return hpi == null ? null : hpi.getBusinessKey();
    }

    // ==================== 审批办理 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> completeTask(String taskId, CompleteTaskRequest req) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_FOUND);
        }
        // 阶段14i: 任务办理节点授权纵深校验(开关开+非admin 时任务所属节点须在授权集合; 与实例运维 assertNodeIdAccessible 同口径)
        assertNodeIdAccessible(resolveNodeIdByPdId(task.getProcessDefinitionId(), null));
        String loginId = currentLoginId();
        if (task.getAssignee() != null && !task.getAssignee().equals(loginId)) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_ASSIGNEE);
        }
        boolean approved = Boolean.TRUE.equals(req.getApproved());
        String piId = task.getProcessInstanceId();
        String businessKey = businessKeyOf(piId);

        Map<String, Object> vars = req.getVariables() != null ? new HashMap<>(req.getVariables()) : new HashMap<>();
        vars.put("approved", approved);

        // 审批意见写入 Flowable 评论(引擎侧留痕)
        if (req.getComment() != null && !req.getComment().isBlank()) {
            taskService.addComment(taskId, piId, req.getComment());
        }
        taskService.complete(taskId, vars);

        // 写 CMPP 审批记录
        WfApprovalRecord record = new WfApprovalRecord();
        record.setProcessInstanceId(piId);
        record.setTaskId(taskId);
        record.setTaskName(task.getName());
        record.setProcessDefId(task.getProcessDefinitionId());
        record.setBusinessKey(businessKey);
        record.setApproverId(loginId);
        record.setApproverName(currentUserName(loginId));
        record.setAction(approved ? "APPROVE" : "REJECT");
        record.setComment(req.getComment());
        approvalRecordMapper.insert(record);

        // 判断流程是否结束
        ProcessInstance running = runtimeService.createProcessInstanceQuery()
                .processInstanceId(piId).singleResult();
        boolean finished = running == null;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("processInstanceId", piId);
        result.put("finished", finished);
        result.put("approved", approved);
        if (!finished) {
            Task next = taskService.createTaskQuery().processInstanceId(piId).singleResult();
            result.put("nextTaskId", next == null ? null : next.getId());
            result.put("nextTaskName", next == null ? null : next.getName());
        } else {
            // 流程结束: 回写表单数据状态(2 审批通过 / 3 审批驳回)
            writeBackFormDataStatus(businessKey, approved);
            HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                    .processInstanceId(piId).singleResult();
            result.put("endTime", hpi == null ? null : toLocalDateTime(hpi.getEndTime()));
        }
        return result;
    }

    /** businessKey 为表单数据 ID 时回写 form_data.status: 通过=2, 驳回=3 */
    private void writeBackFormDataStatus(String businessKey, boolean approved) {
        if (businessKey == null || businessKey.isBlank() || !businessKey.matches("\\d+")) {
            return;
        }
        try {
            Long dataId = Long.parseLong(businessKey);
            FormData formData = formDataMapper.selectById(dataId);
            if (formData != null) {
                formData.setStatus(approved ? 2 : 3);
                formDataMapper.updateById(formData);
            }
        } catch (Exception e) {
            log.warn("审批结束回写表单数据状态失败 businessKey={}: {}", businessKey, e.getMessage());
        }
    }

    // ==================== 实例监控 ====================

    @Override
    public PageResult<Map<String, Object>> pageInstances(long pageNum, long pageSize, String keyword, Long nodeId) {
        // 阶段14e: 显式 nodeId 越权始终拦截(与 form/content 域 checkNodeAccessible 一致)
        dataScopeHelper.checkNodeAccessible(nodeId);

        // 阶段14h: 节点/发起人/关键词筛选 + 计数 + 当前页 ID 全部下推 SQL(WfInstancePageMapper),
        // 替代阶段14e 的 "historyService.list() 全量拉取 -> JVM 内存过滤 -> subList 分页 ->
        // 对全部命中实例逐条 instanceRow N+1 富化"。节点归属口径与 resolveNodeIdByPdId 一致。
        Long nodeFilter = resolveInstanceNodeFilter(nodeId);
        String startUserFilter = resolveInstanceStartUserFilter();
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim();

        long total = instancePageMapper.countInstancePage(nodeFilter, startUserFilter, kw);
        if (total <= 0) {
            return PageResult.empty(pageNum, pageSize);
        }
        long safePageNum = Math.max(pageNum, 1L);
        long offset = (safePageNum - 1) * pageSize;
        List<String> pageIds = instancePageMapper.selectInstancePageIds(
                nodeFilter, startUserFilter, kw, offset, pageSize);
        if (pageIds == null || pageIds.isEmpty()) {
            // 超界页(offset 已超出 total): records 为空但 total 必须原样保留,
            // 否则前端分页器会因 total=0 丢失总页数/页码(阶段14h 冒烟 A12 回归)。
            return new PageResult<>(new ArrayList<>(), total, pageNum, pageSize);
        }

        // 仅按当前页 ID 取回 Flowable 历史实例, 复用 instanceRow 富化(运行态挂起/当前任务/时间)。
        // processInstanceIds 不保证返回顺序, 这里按 SQL 已排序的 pageIds 重排, 保证分页顺序稳定。
        List<HistoricProcessInstance> hpis = historyService.createHistoricProcessInstanceQuery()
                .processInstanceIds(new HashSet<>(pageIds)).list();
        Map<String, HistoricProcessInstance> hpiById = new HashMap<>();
        for (HistoricProcessInstance hpi : hpis) {
            hpiById.put(hpi.getId(), hpi);
        }
        List<Map<String, Object>> records = new ArrayList<>(pageIds.size());
        for (String id : pageIds) {
            HistoricProcessInstance hpi = hpiById.get(id);
            if (hpi != null) {
                records.add(instanceRow(hpi));
            }
        }
        return new PageResult<>(records, total, pageNum, pageSize);
    }

    private Map<String, Object> instanceRow(HistoricProcessInstance hpi) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("processInstanceId", hpi.getId());
        row.put("processDefinitionId", hpi.getProcessDefinitionId());
        row.put("processDefinitionName", hpi.getProcessDefinitionName());
        row.put("businessKey", hpi.getBusinessKey());
        row.put("title", hpi.getName());
        row.put("startUserId", hpi.getStartUserId());
        row.put("startTime", toLocalDateTime(hpi.getStartTime()));
        row.put("endTime", toLocalDateTime(hpi.getEndTime()));
        boolean running = hpi.getEndTime() == null;
        boolean suspended = false;
        if (running) {
            // 阶段14c: 运行中实例需查运行时表判断是否被管理员挂起
            ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                    .processInstanceId(hpi.getId()).singleResult();
            suspended = pi != null && pi.isSuspended();
        }
        // 阶段14c: 运行中区分 RUNNING / SUSPENDED(挂起), 已结束为 COMPLETED
        row.put("state", !running ? "COMPLETED" : (suspended ? "SUSPENDED" : "RUNNING"));
        row.put("suspended", suspended);
        if (running) {
            Task current = taskService.createTaskQuery().processInstanceId(hpi.getId()).singleResult();
            row.put("currentTaskName", current == null ? null : current.getName());
            row.put("currentTaskId", current == null ? null : current.getId());
            row.put("currentTaskDefinitionKey", current == null ? null : current.getTaskDefinitionKey());
        } else {
            row.put("currentTaskName", null);
            row.put("currentTaskId", null);
            row.put("currentTaskDefinitionKey", null);
        }
        return row;
    }

    @Override
    public Map<String, Object> instanceDetail(String processInstanceId) {
        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (hpi == null) {
            throw new BusinessException(ResultCode.WF_INSTANCE_NOT_FOUND);
        }
        // 阶段14e: 单实例详情节点授权校验(开关开启且非 admin)
        assertInstanceAccessible(hpi);
        Map<String, Object> detail = instanceRow(hpi);

        // 当前活动任务
        List<Task> activeTasks = taskService.createTaskQuery().processInstanceId(processInstanceId).list();
        List<Map<String, Object>> tasks = new ArrayList<>();
        for (Task t : activeTasks) {
            Map<String, Object> tm = new LinkedHashMap<>();
            tm.put("taskId", t.getId());
            tm.put("taskName", t.getName());
            tm.put("assignee", t.getAssignee());
            tm.put("createTime", toLocalDateTime(t.getCreateTime()));
            tasks.add(tm);
        }
        detail.put("activeTasks", tasks);

        // 审批记录(时间线)
        detail.put("records", records(processInstanceId));

        // 流程变量(历史)
        Map<String, Object> variables = new LinkedHashMap<>();
        historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstanceId).list()
                .forEach(v -> variables.put(v.getVariableName(), v.getValue()));
        detail.put("variables", variables);
        return detail;
    }

    @Override
    public void terminateInstance(String processInstanceId, String reason) {
        ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (pi == null) {
            throw new BusinessException(ResultCode.WF_INSTANCE_FINISHED);
        }
        // 阶段14f: 运维终止资源级节点校验(功能权限 workflow:instance:terminate 已收口, 此为纵深防御)
        assertRuntimeInstanceAccessible(pi);
        runtimeService.deleteProcessInstance(processInstanceId, reason);
        WfApprovalRecord record = new WfApprovalRecord();
        record.setProcessInstanceId(processInstanceId);
        record.setProcessDefId(pi.getProcessDefinitionId());
        record.setBusinessKey(pi.getBusinessKey());
        record.setApproverId(currentLoginId());
        record.setApproverName(currentUserName(currentLoginId()));
        record.setAction("TERMINATE");
        record.setComment(reason);
        approvalRecordMapper.insert(record);
    }

    // ==================== 阶段14c: 实例级挂起 / 恢复 / 重试 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void suspendInstance(String processInstanceId, String reason) {
        ProcessInstance pi = requireRunningInstance(processInstanceId);
        if (pi.isSuspended()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "流程实例已处于挂起状态, 无需重复挂起");
        }
        runtimeService.suspendProcessInstanceById(processInstanceId);
        writeOpsRecord(pi, "SUSPEND", reason == null || reason.isBlank() ? "管理员挂起流程实例" : reason);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void activateInstance(String processInstanceId, String reason) {
        ProcessInstance pi = requireRunningInstance(processInstanceId);
        if (!pi.isSuspended()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "流程实例未挂起, 无需恢复");
        }
        runtimeService.activateProcessInstanceById(processInstanceId);
        writeOpsRecord(pi, "ACTIVATE", reason == null || reason.isBlank() ? "管理员恢复流程实例" : reason);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> retryInstance(String processInstanceId, String targetActivityId, String comment) {
        ProcessInstance pi = requireRunningInstance(processInstanceId);
        boolean autoActivated = false;
        // 1) 挂起态先自动恢复, 否则作业/活动状态操作无法执行
        if (pi.isSuspended()) {
            runtimeService.activateProcessInstanceById(processInstanceId);
            autoActivated = true;
        }
        // 2) 重试失败作业(DeadLetterJob): 重新置为可执行, 重试次数置 3
        int retriedJobs = 0;
        // Flowable 7: DeadLetterJob 统一为 org.flowable.job.api.Job
        List<Job> deadJobs = managementService.createDeadLetterJobQuery()
                .processInstanceId(processInstanceId).list();
        for (Job job : deadJobs) {
            managementService.moveDeadLetterJobToExecutableJob(job.getId(), 3);
            retriedJobs++;
        }
        // 3) 可选活动节点回退/跳转(changeActivityState), 用于驳回后回退到指定审批节点重新办理
        String movedFrom = null;
        String movedTo = null;
        if (targetActivityId != null && !targetActivityId.isBlank()) {
            Task current = taskService.createTaskQuery()
                    .processInstanceId(processInstanceId)
                    .orderByTaskCreateTime().asc().singleResult();
            if (current == null) {
                throw new BusinessException(ResultCode.WF_TASK_NOT_FOUND, "当前无活动任务, 无法跳转节点");
            }
            movedFrom = current.getTaskDefinitionKey();
            if (targetActivityId.trim().equals(movedFrom)) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "目标节点与当前节点相同, 无需跳转");
            }
            runtimeService.createChangeActivityStateBuilder()
                    .processInstanceId(processInstanceId)
                    .moveActivityIdTo(movedFrom, targetActivityId.trim())
                    .changeState();
            movedTo = targetActivityId.trim();
        }
        // 4) 审计留痕(审批时间线可见)
        StringBuilder detail = new StringBuilder("重试流程实例");
        if (autoActivated) {
            detail.append("(挂起态已自动恢复)");
        }
        detail.append(", 重试失败作业 ").append(retriedJobs).append(" 个");
        if (movedTo != null) {
            detail.append(", 活动节点 ").append(movedFrom).append(" -> ").append(movedTo);
        }
        if (comment != null && !comment.isBlank()) {
            detail.append("; 意见: ").append(comment);
        }
        writeOpsRecord(pi, "RETRY", detail.toString());

        // 5) 返回最新运行态与当前活动任务, 供前端刷新
        ProcessInstance latest = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("processInstanceId", processInstanceId);
        result.put("suspended", latest != null && latest.isSuspended());
        result.put("autoActivated", autoActivated);
        result.put("retriedJobs", retriedJobs);
        result.put("movedFrom", movedFrom);
        result.put("movedTo", movedTo);
        List<Map<String, Object>> currentTasks = new ArrayList<>();
        for (Task t : taskService.createTaskQuery().processInstanceId(processInstanceId).list()) {
            Map<String, Object> tm = new LinkedHashMap<>();
            tm.put("taskId", t.getId());
            tm.put("taskName", t.getName());
            tm.put("taskDefinitionKey", t.getTaskDefinitionKey());
            tm.put("assignee", t.getAssignee());
            currentTasks.add(tm);
        }
        result.put("currentTasks", currentTasks);
        return result;
    }

    /** 查运行中实例; 不存在(已结束/已删除)统一抛 WF_INSTANCE_FINISHED */
    private ProcessInstance requireRunningInstance(String processInstanceId) {
        ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (pi == null) {
            throw new BusinessException(ResultCode.WF_INSTANCE_FINISHED);
        }
        // 阶段14f: 挂起/恢复/重试统一经此入口, 做资源级节点校验(与 terminate 同口径)
        assertRuntimeInstanceAccessible(pi);
        return pi;
    }

    /** 实例运维动作写审批记录(与 terminate 同一留痕族, 前端审批时间线直接展示) */
    private void writeOpsRecord(ProcessInstance pi, String action, String comment) {
        WfApprovalRecord record = new WfApprovalRecord();
        record.setProcessInstanceId(pi.getId());
        record.setProcessDefId(pi.getProcessDefinitionId());
        record.setBusinessKey(pi.getBusinessKey());
        record.setApproverId(currentLoginId());
        record.setApproverName(currentUserName(currentLoginId()));
        record.setAction(action);
        record.setComment(comment);
        approvalRecordMapper.insert(record);
    }

    @Override
    public List<WfApprovalRecord> records(String processInstanceId) {
        // 阶段14e: 审批记录同样做单实例节点授权校验(开关开启且非 admin)
        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (hpi != null) {
            assertInstanceAccessible(hpi);
        }
        return approvalRecordMapper.selectList(new LambdaQueryWrapper<WfApprovalRecord>()
                .eq(WfApprovalRecord::getProcessInstanceId, processInstanceId)
                .orderByAsc(WfApprovalRecord::getCreateTime)
                .orderByAsc(WfApprovalRecord::getId));
    }

    // ==================== 阶段14e: 节点(类租户)数据隔离 ====================

    /**
     * 资源级访问(详情/审批记录)的授权节点集合: 非 admin 且开关开启时返回; admin 或开关关闭返回 null(不做限制)。
     * 与 DataScopeHelper.checkNodeAccessible 同口径(显式授权集合), 用于防止直接改 URL 越权访问其他节点实例;
     * 授权快照缺失(非 admin)安全退化为会话当前节点; 空集合表示无任何授权。
     * 注意: 实例列表行级过滤在阶段14h 已下推 SQL, 由 {@link #resolveInstanceNodeFilter}
     * 与 {@link #resolveInstanceStartUserFilter} 计算过滤值后交 WfInstancePageMapper 执行
     * (scope=2 当前节点 / scope=3 本人); 待办/已办仍走 {@link #taskNodeVisible} 内存谓词。
     */
    private List<Long> visibleNodeIds() {
        if (dataScopeHelper.isAdmin() || !dataScopeHelper.isIsolationEnabled()) {
            return null;
        }
        List<Long> auth = dataScopeHelper.authorizedNodeIds();
        return auth == null ? List.of(dataScopeHelper.currentNodeId()) : auth;
    }

    /** 流程定义 ID -> 所属节点 ID(wf_process_ext), 带单次查询缓存; 未绑定返回 null */
    private Long resolveNodeIdByPdId(String processDefinitionId, Map<String, Long> cache) {
        if (processDefinitionId == null || processDefinitionId.isBlank()) {
            return null;
        }
        if (cache != null && cache.containsKey(processDefinitionId)) {
            return cache.get(processDefinitionId);
        }
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessDefId, processDefinitionId)
                .last("limit 1"));
        Long nodeId = ext == null ? null : ext.getNodeId();
        if (cache != null) {
            cache.put(processDefinitionId, nodeId);
        }
        return nodeId;
    }

    /**
     * 阶段14h: 计算实例列表最终节点过滤值(与旧内存谓词 listRowVisible + 显式 nodeId 完全同口径)。
     * <ul>
     *   <li>显式 nodeId 优先(已过 checkNodeAccessible, admin/普通用户均可, 含 admin 主动筛选),
     *       即使灰度开关关闭也生效(前端节点筛选), 与旧实现显式条件无条件执行一致;</li>
     *   <li>否则灰度开关开 + 非 admin + scope=2 时, 取会话当前节点(本节点视角);</li>
     *   <li>其余(admin / 开关关 / scope=1 / 快照缺失)不按节点过滤, 返回 null。</li>
     * </ul>
     * 节点归属由 WfInstancePageMapper 经 wf_process_ext.process_def_id -> node_id 子查询判定,
     * 与 {@link #resolveNodeIdByPdId} 同口径(取最早一条未删除扩展)。
     */
    private Long resolveInstanceNodeFilter(Long requestedNodeId) {
        if (requestedNodeId != null) {
            return requestedNodeId;
        }
        if (dataScopeHelper.isIsolationEnabled() && !dataScopeHelper.isAdmin()) {
            Integer scope = dataScopeHelper.currentDataScope();
            if (scope != null && scope == 2) {
                return dataScopeHelper.currentNodeId();
            }
        }
        return null;
    }

    /**
     * 阶段14h: scope=3(本人)发起人过滤值; 与旧 listRowVisible 的 scope=3 分支一致。
     * 仅灰度开关开 + 非 admin + scope=3 时返回当前用户 ID 字符串, 否则返回 null。
     */
    private String resolveInstanceStartUserFilter() {
        if (dataScopeHelper.isIsolationEnabled() && !dataScopeHelper.isAdmin()) {
            Integer scope = dataScopeHelper.currentDataScope();
            if (scope != null && scope == 3) {
                return String.valueOf(dataScopeHelper.currentUserId());
            }
        }
        return null;
    }

    /** 待办/已办任务行级可见性: assignee 已天然按人隔离, 仅 scope=2 需按流程定义所属节点过滤 */
    private boolean taskNodeVisible(String processDefinitionId, Map<String, Long> cache) {
        if (dataScopeHelper.isAdmin() || !dataScopeHelper.isIsolationEnabled()) {
            return true;
        }
        Integer scope = dataScopeHelper.currentDataScope();
        if (scope == null || scope != 2) {
            return true;
        }
        Long taskNodeId = resolveNodeIdByPdId(processDefinitionId, cache);
        Long effective = dataScopeHelper.effectiveNodeId(null);
        return taskNodeId != null && taskNodeId.equals(effective);
    }

    /** 发起时按流程 key 取最新版本定义的所属节点 */
    private Long resolveStartNodeId(String processKey) {
        try {
            ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                    .processDefinitionKey(processKey)
                    .latestVersion()
                    .singleResult();
            return pd == null ? null : resolveNodeIdByPdId(pd.getId(), null);
        } catch (Exception e) {
            log.warn("解析流程定义节点失败 key={}: {}", processKey, e.getMessage());
            return null;
        }
    }

    /** 详情/审批记录等单实例资源访问的节点授权校验(开关开启且非 admin 时生效) */
    private void assertInstanceAccessible(HistoricProcessInstance hpi) {
        if (hpi == null) {
            return;
        }
        assertNodeIdAccessible(resolveNodeIdByPdId(hpi.getProcessDefinitionId(), null));
    }

    /** 运行时实例(ProcessInstance)运维操作的节点授权校验(阶段14f, terminate/挂起/恢复/重试) */
    private void assertRuntimeInstanceAccessible(ProcessInstance pi) {
        if (pi == null) {
            return;
        }
        assertNodeIdAccessible(resolveNodeIdByPdId(pi.getProcessDefinitionId(), null));
    }

    /** 设计时流程定义(按流程定义 ID)资源级节点校验(阶段14f, XML 回显) */
    private void assertDefinitionNodeAccessible(String processDefinitionId) {
        assertNodeIdAccessible(resolveNodeIdByPdId(processDefinitionId, null));
    }

    /** 设计时流程定义(按 processKey 查 wf_process_ext)资源级节点校验(阶段14f, 版本/回滚/表单绑定) */
    private void assertDefinitionKeyAccessible(String processKey) {
        if (processKey == null || processKey.isBlank()) {
            return;
        }
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, processKey).last("limit 1"));
        assertNodeIdAccessible(ext == null ? null : ext.getNodeId());
    }

    /**
     * 资源级节点授权核心: 开关关/admin 直接放行; 开关开且非 admin 时, 节点必须在授权集合内,
     * 节点无法解析(null)同样拒绝(安全优先)。与 DataScopeHelper.checkNodeAccessible 同授权口径,
     * 区别在于本方法用于"无显式 nodeId 参数的单资源访问"(详情/XML/运维)。
     */
    private void assertNodeIdAccessible(Long nodeId) {
        List<Long> visibleNodes = visibleNodeIds();
        if (visibleNodes == null) {
            return;
        }
        if (nodeId == null || !visibleNodes.contains(nodeId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该流程资源(节点数据隔离)");
        }
    }

    // ==================== 工具 ====================

    private String currentLoginId() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "0";
        }
    }

    /** 查 sys_user 姓名(同库 JdbcTemplate, 避免 business 反向依赖 system 模块); 失败兜底登录ID */
    private String currentUserName(String loginId) {
        if (loginId == null || "0".equals(loginId)) {
            return "系统";
        }
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT cn_name, username FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1", loginId);
            if (!rows.isEmpty()) {
                Object cn = rows.get(0).get("cn_name");
                Object un = rows.get(0).get("username");
                if (cn != null && !cn.toString().isBlank()) {
                    return cn.toString();
                }
                return un == null ? loginId : un.toString();
            }
        } catch (Exception ignored) {
            // 表/字段异常时降级为登录 ID
        }
        return loginId;
    }

    private LocalDateTime toLocalDateTime(Date date) {
        if (date == null) {
            return null;
        }
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
    }
}
