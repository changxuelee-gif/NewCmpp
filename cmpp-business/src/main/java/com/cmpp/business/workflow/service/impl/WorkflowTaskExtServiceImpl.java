package com.cmpp.business.workflow.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.workflow.entity.WfApprovalRecord;
import com.cmpp.business.workflow.entity.WfEventLog;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.mapper.WfApprovalRecordMapper;
import com.cmpp.business.workflow.mapper.WfEventLogMapper;
import com.cmpp.business.workflow.mapper.WfProcessExtMapper;
import com.cmpp.business.workflow.service.WorkflowTaskExtService;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.task.api.Task;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流任务运行时增强服务实现 (阶段6)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 候选组来源: sys_user_role 关联 sys_role.role_code(阶段4 RBAC);
 * 认领/转办/委派均写 wf_approval_record(动作枚举扩展) 与 wf_event_log 双留痕。
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowTaskExtServiceImpl implements WorkflowTaskExtService {

    private final TaskService taskService;
    private final RuntimeService runtimeService;
    private final HistoryService historyService;
    private final WfApprovalRecordMapper approvalRecordMapper;
    private final WfEventLogMapper eventLogMapper;
    private final JdbcTemplate jdbcTemplate;
    /** 阶段14i: 任务运行时节点隔离(增强待办行级过滤 + 任务写操作资源级授权校验) */
    private final DataScopeHelper dataScopeHelper;
    private final WfProcessExtMapper processExtMapper;

    // ==================== 增强待办 ====================

    @Override
    public List<Map<String, Object>> todoEnhanced() {
        String loginId = currentLoginId();
        List<String> groupCodes = currentRoleCodes(loginId);

        // 三路查询合并去重: 已指派给我 / 候选用户 / 候选组(角色)
        Map<String, Task> merged = new LinkedHashMap<>();
        taskService.createTaskQuery().taskAssignee(loginId)
                .orderByTaskCreateTime().desc().list()
                .forEach(t -> merged.put(t.getId(), t));
        taskService.createTaskQuery().taskCandidateUser(loginId)
                .orderByTaskCreateTime().desc().list()
                .forEach(t -> merged.putIfAbsent(t.getId(), t));
        if (groupCodes != null && !groupCodes.isEmpty()) {
            taskService.createTaskQuery().taskCandidateGroupIn(groupCodes)
                    .orderByTaskCreateTime().desc().list()
                    .forEach(t -> merged.putIfAbsent(t.getId(), t));
        }

        List<Map<String, Object>> result = new ArrayList<>();
        // 阶段14i: 增强待办(assignee/候选用户/候选组三路合并去重)统一做节点行级过滤。
        // 与 WorkflowServiceImpl.taskNodeVisible 完全同口径: admin/灰度开关关放行;
        // 开关开+非admin+scope=2 时仅保留流程定义所属节点=会话当前节点的任务; scope=1/3 不追加。
        // 三路 Task 均带 processDefinitionId, 在合并后统一过滤, 候选用户/候选组任务同样受控。
        Map<String, Long> nodeCache = new HashMap<>();
        for (Task t : merged.values()) {
            if (!taskNodeVisible(t.getProcessDefinitionId(), nodeCache)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("taskId", t.getId());
            row.put("taskName", t.getName());
            row.put("processInstanceId", t.getProcessInstanceId());
            row.put("processDefinitionId", t.getProcessDefinitionId());
            row.put("taskDefinitionKey", t.getTaskDefinitionKey());
            row.put("createTime", toLocalDateTime(t.getCreateTime()));
            row.put("assignee", t.getAssignee());
            row.put("delegationState", t.getDelegationState() == null ? null : t.getDelegationState().name());
            row.put("businessKey", businessKeyOf(t.getProcessInstanceId()));

            // 候选身份链接(候选用户/组)
            List<String> candidateUsers = new ArrayList<>();
            List<String> candidateGroups = new ArrayList<>();
            for (IdentityLink link : taskService.getIdentityLinksForTask(t.getId())) {
                if ("candidate".equals(link.getType())) {
                    if (link.getUserId() != null) {
                        candidateUsers.add(link.getUserId());
                    }
                    if (link.getGroupId() != null) {
                        candidateGroups.add(link.getGroupId());
                    }
                }
            }
            row.put("candidateUsers", candidateUsers);
            row.put("candidateGroups", candidateGroups);
            row.put("claimable", t.getAssignee() == null);

            // 会签多实例进度
            row.putAll(multiInstanceProgress(t));
            result.add(row);
        }
        return result;
    }

    /** 读取多实例(会签)进度变量; 非多实例任务返回 multiInstance=false */
    private Map<String, Object> multiInstanceProgress(Task t) {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            Object nrOfInstances = taskService.getVariable(t.getId(), "nrOfInstances");
            if (nrOfInstances == null) {
                m.put("multiInstance", false);
                return m;
            }
            m.put("multiInstance", true);
            m.put("nrOfInstances", nrOfInstances);
            m.put("nrOfCompletedInstances", taskService.getVariable(t.getId(), "nrOfCompletedInstances"));
            m.put("nrOfActiveInstances", taskService.getVariable(t.getId(), "nrOfActiveInstances"));
        } catch (Exception e) {
            m.put("multiInstance", false);
        }
        return m;
    }

    // ==================== 认领 / 取消认领 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void claim(String taskId) {
        Task task = mustTask(taskId);
        assertTaskNodeAccessible(task); // 阶段14i: 认领前节点授权校验(纵深防御)
        String loginId = currentLoginId();
        if (task.getAssignee() != null && !task.getAssignee().isBlank()) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_ASSIGNEE, "任务已被 " + task.getAssignee() + " 认领");
        }
        if (!isCandidate(task, loginId) && !isAdmin(loginId)) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_ASSIGNEE, "当前用户不在该任务的候选用户/候选组中");
        }
        taskService.claim(taskId, loginId);
        recordApproval(task, loginId, "CLAIM", "认领任务");
        recordEvent(task, "CLAIM", loginId, "认领任务");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unclaim(String taskId) {
        Task task = mustTask(taskId);
        assertTaskNodeAccessible(task); // 阶段14i: 取消认领前节点授权校验
        String loginId = currentLoginId();
        if (task.getAssignee() == null || (!task.getAssignee().equals(loginId) && !isAdmin(loginId))) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_ASSIGNEE, "仅当前办理人可取消认领");
        }
        taskService.unclaim(taskId);
        recordApproval(task, loginId, "UNCLAIM", "取消认领, 释放回候选池");
        recordEvent(task, "UNCLAIM", loginId, "取消认领");
    }

    // ==================== 转办 / 委派 / 归还 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> transfer(String taskId, String targetUserId, String comment) {
        if (targetUserId == null || targetUserId.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "目标用户不能为空");
        }
        Task task = mustTask(taskId);
        assertTaskNodeAccessible(task); // 阶段14i: 转办前节点授权校验
        String loginId = currentLoginId();
        ensureAssignee(task, loginId);
        taskService.setAssignee(taskId, targetUserId);
        String detail = "转办给用户 " + targetUserId + (comment == null ? "" : "; 意见: " + comment);
        recordApproval(task, loginId, "TRANSFER", detail);
        recordEvent(task, "TRANSFER", loginId, detail);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("taskId", taskId);
        r.put("assignee", targetUserId);
        r.put("action", "TRANSFER");
        return r;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> delegate(String taskId, String targetUserId, String comment) {
        if (targetUserId == null || targetUserId.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "被委派人不能为空");
        }
        Task task = mustTask(taskId);
        assertTaskNodeAccessible(task); // 阶段14i: 委派前节点授权校验
        String loginId = currentLoginId();
        ensureAssignee(task, loginId);
        // delegateTask: assignee=被委派人, owner=原办理人, delegationState=PENDING
        taskService.delegateTask(taskId, targetUserId);
        String detail = "委派给用户 " + targetUserId + (comment == null ? "" : "; 意见: " + comment);
        recordApproval(task, loginId, "DELEGATE", detail);
        recordEvent(task, "DELEGATE", loginId, detail);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("taskId", taskId);
        r.put("assignee", targetUserId);
        r.put("owner", loginId);
        r.put("action", "DELEGATE");
        return r;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resolve(String taskId, String comment) {
        Task task = mustTask(taskId);
        assertTaskNodeAccessible(task); // 阶段14i: 委派归还前节点授权校验
        String loginId = currentLoginId();
        try {
            taskService.resolveTask(taskId);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_ASSIGNEE, "委派归还失败: " + e.getMessage());
        }
        recordApproval(task, loginId, "RESOLVE", "委派办理完成并归还委托人" + (comment == null ? "" : "; " + comment));
        recordEvent(task, "RESOLVE", loginId, "委派归还");
    }

    // ==================== 事件查询 ====================

    @Override
    public List<WfEventLog> events(String processInstanceId, String taskId) {
        // 阶段14i: 带任务/实例上下文的事件查询先做节点授权校验(防改 URL 跨节点读审计日志)
        assertEventNodeAccessible(processInstanceId, taskId);
        LambdaQueryWrapper<WfEventLog> qw = new LambdaQueryWrapper<>();
        if (processInstanceId != null && !processInstanceId.isBlank()) {
            qw.eq(WfEventLog::getProcessInstanceId, processInstanceId);
        }
        if (taskId != null && !taskId.isBlank()) {
            qw.eq(WfEventLog::getTaskId, taskId);
        }
        qw.orderByDesc(WfEventLog::getCreateTime).orderByDesc(WfEventLog::getId);
        return eventLogMapper.selectList(qw);
    }

    // ==================== 阶段14i: 任务运行时节点隔离 ====================

    /**
     * 流程定义 ID -> 所属节点 ID(wf_process_ext), 带单次请求缓存; 未绑定返回 null。
     * 与 WorkflowServiceImpl.resolveNodeIdByPdId 同口径(取最早一条未删除扩展, @TableLogic 自动过滤 deleted)。
     */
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
     * 增强待办任务行级可见性(scope=2 当前节点); 与 WorkflowServiceImpl.taskNodeVisible 同口径。
     * assignee/候选用户/候选组已天然按人/组隔离, 这里仅在 scope=2 时追加节点过滤。
     */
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

    /** 任务写操作(认领/取消认领/转办/委派/归还)资源级节点授权校验: 开关开+非admin 时任务所属节点必须在授权集合内 */
    private void assertTaskNodeAccessible(Task task) {
        if (task == null) {
            return;
        }
        assertNodeIdAccessible(resolveNodeIdByPdId(task.getProcessDefinitionId(), null));
    }

    /**
     * 资源级节点授权核心(与 WorkflowServiceImpl.assertNodeIdAccessible 同口径):
     * 开关关/admin 直接放行; 开关开且非 admin 时节点必须在授权集合内, 节点无法解析(null)安全拒绝。
     * 授权快照缺失退化为会话当前节点(与 14e 一致)。
     */
    private void assertNodeIdAccessible(Long nodeId) {
        if (dataScopeHelper.isAdmin() || !dataScopeHelper.isIsolationEnabled()) {
            return;
        }
        List<Long> auth = dataScopeHelper.authorizedNodeIds();
        List<Long> visibleNodes = auth == null ? List.of(dataScopeHelper.currentNodeId()) : auth;
        if (nodeId == null || !visibleNodes.contains(nodeId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作该流程任务(节点数据隔离)");
        }
    }

    /** 事件日志单资源查询(带 taskId/processInstanceId)的节点授权校验; 无上下文的列表查询保持登录即可(后续按授权集合 SQL 过滤) */
    private void assertEventNodeAccessible(String processInstanceId, String taskId) {
        boolean hasCtx = (taskId != null && !taskId.isBlank())
                || (processInstanceId != null && !processInstanceId.isBlank());
        if (!hasCtx) {
            return;
        }
        Long nodeId = null;
        if (taskId != null && !taskId.isBlank()) {
            Task t = taskService.createTaskQuery().taskId(taskId).singleResult();
            if (t != null) {
                nodeId = resolveNodeIdByPdId(t.getProcessDefinitionId(), null);
            }
        }
        if (nodeId == null && processInstanceId != null && !processInstanceId.isBlank()) {
            HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                    .processInstanceId(processInstanceId).singleResult();
            if (hpi != null) {
                nodeId = resolveNodeIdByPdId(hpi.getProcessDefinitionId(), null);
            }
        }
        assertNodeIdAccessible(nodeId);
    }

    // ==================== 内部工具 ====================

    private Task mustTask(String taskId) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_FOUND);
        }
        return task;
    }

    private void ensureAssignee(Task task, String loginId) {
        if (task.getAssignee() == null || (!task.getAssignee().equals(loginId) && !isAdmin(loginId))) {
            throw new BusinessException(ResultCode.WF_TASK_NOT_ASSIGNEE);
        }
    }

    /** 当前用户是否为任务候选用户/候选组 */
    private boolean isCandidate(Task task, String loginId) {
        List<String> groupCodes = currentRoleCodes(loginId);
        for (IdentityLink link : taskService.getIdentityLinksForTask(task.getId())) {
            if (!"candidate".equals(link.getType())) {
                continue;
            }
            if (loginId.equals(link.getUserId())) {
                return true;
            }
            if (link.getGroupId() != null && groupCodes.contains(link.getGroupId())) {
                return true;
            }
        }
        return false;
    }

    /** 查当前用户角色编码(候选组对齐 sys_role.role_code) */
    private List<String> currentRoleCodes(String loginId) {
        if (loginId == null || loginId.isBlank() || "0".equals(loginId)) {
            return new ArrayList<>();
        }
        try {
            return jdbcTemplate.queryForList(
                    "SELECT r.role_code FROM sys_user_role ur " +
                            "JOIN sys_role r ON r.id = ur.role_id " +
                            "WHERE ur.user_id = ? AND r.deleted = 0 AND r.status = 0",
                    String.class, loginId);
        } catch (Exception e) {
            log.warn("[工作流] 查询用户角色失败 loginId={}: {}", loginId, e.getMessage());
            return new ArrayList<>();
        }
    }

    private boolean isAdmin(String loginId) {
        if (loginId == null) {
            return false;
        }
        try {
            List<String> names = jdbcTemplate.queryForList(
                    "SELECT username FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1", String.class, loginId);
            return !names.isEmpty() && "admin".equals(names.get(0));
        } catch (Exception e) {
            return false;
        }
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

    private void recordApproval(Task task, String operatorId, String action, String comment) {
        try {
            WfApprovalRecord record = new WfApprovalRecord();
            record.setProcessInstanceId(task.getProcessInstanceId());
            record.setTaskId(task.getId());
            record.setTaskName(task.getName());
            record.setProcessDefId(task.getProcessDefinitionId());
            record.setBusinessKey(businessKeyOf(task.getProcessInstanceId()));
            record.setApproverId(operatorId);
            record.setApproverName(currentUserName(operatorId));
            record.setAction(action);
            record.setComment(comment);
            approvalRecordMapper.insert(record);
        } catch (Exception e) {
            log.warn("[工作流] 审批留痕失败 taskId={}: {}", task.getId(), e.getMessage());
        }
    }

    private void recordEvent(Task task, String eventType, String operatorId, String detail) {
        try {
            WfEventLog e = new WfEventLog();
            e.setProcessInstanceId(task.getProcessInstanceId());
            e.setTaskId(task.getId());
            e.setTaskName(task.getName());
            e.setEventType(eventType);
            e.setOperatorId(operatorId);
            e.setOperatorName(currentUserName(operatorId));
            e.setDetail(detail);
            e.setCreateTime(LocalDateTime.now());
            eventLogMapper.insert(e);
        } catch (Exception ex) {
            log.warn("[工作流] 事件留痕失败 taskId={}: {}", task.getId(), ex.getMessage());
        }
    }

    private String currentLoginId() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "0";
        }
    }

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
            // 降级为登录 ID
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
