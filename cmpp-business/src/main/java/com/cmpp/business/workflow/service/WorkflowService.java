package com.cmpp.business.workflow.service;

import com.cmpp.business.workflow.dto.CompleteTaskRequest;
import com.cmpp.business.workflow.dto.StartInstanceRequest;
import com.cmpp.business.workflow.entity.WfApprovalRecord;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 审核工作流服务 (阶段2, Flowable 7)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 覆盖: 流程定义查询/部署、发起实例、待办/已办、审批办理、实例监控、审批记录、终止。
 *
 * @author licx
 */
public interface WorkflowService {

    /**
     * 流程定义业务扩展分页。
     * 阶段14f: 新增 nodeId 可选节点过滤; 非 admin 显式越权 nodeId 由 DataScopeHelper 拦截,
     * 开关 cmpp.node.isolation.enabled 开启时再按 data_scope 对 wf_process_ext.node_id 做行级过滤。
     */
    PageResult<WfProcessExt> pageDefinitions(long pageNum, long pageSize, String keyword, Long nodeId);

    /** 流程定义列表(不分页, 供发起下拉) */
    List<WfProcessExt> listDefinitions();

    /** 部署 BPMN XML 并写业务扩展 */
    WfProcessExt deployDefinition(String name, String key, String xml);

    /** 按流程定义 ID 读取最新部署的 BPMN 2.0 XML(供 bpmn-js 设计器回显) */
    String getDefinitionXml(String processDefinitionId);

    /** 某流程 key 的全部版本(版本历史, 按版本号倒序) */
    List<Map<String, Object>> listVersions(String processKey);

    /** 回滚到指定版本: 读取旧版本 BPMN XML 重新部署为最新版本, 返回最新业务扩展 */
    WfProcessExt rollbackVersion(String processKey, int version);

    /** 绑定表单/所属节点到流程定义业务扩展(设计器内绑定表单) */
    WfProcessExt bindForm(String processKey, Long formId, Long nodeId);

    /** 发起流程实例, 返回流程实例 ID */
    String startInstance(StartInstanceRequest request);

    /** 当前用户待办任务 */
    List<Map<String, Object>> todoTasks();

    /** 当前用户已办任务 */
    List<Map<String, Object>> doneTasks();

    /** 办理任务(同意/驳回), 返回办理结果(是否结束/下一节点) */
    Map<String, Object> completeTask(String taskId, CompleteTaskRequest request);

    /**
     * 流程实例分页(运行中+已结束)。
     * 阶段14e: 新增 nodeId 可选节点过滤; 非 admin 显式越权 nodeId 由 DataScopeHelper 拦截(10003),
     * 开关 cmpp.node.isolation.enabled 开启时再按授权节点集合做行级过滤。
     */
    PageResult<Map<String, Object>> pageInstances(long pageNum, long pageSize, String keyword, Long nodeId);

    /** 流程实例详情: 实例信息 + 当前任务 + 审批记录 + 变量 */
    Map<String, Object> instanceDetail(String processInstanceId);

    /** 终止运行中的流程实例 */
    void terminateInstance(String processInstanceId, String reason);

    /**
     * 挂起运行中的流程实例(Flowable RuntimeService.suspendProcessInstanceById)。
     * 挂起后实例下任务不可办理, 但数据与活动状态保留, 可随时恢复。
     * 开发者 licx 2026-12 阶段14c(对齐旧 WorkflowMgrAction 定义级上下线之外的实例级运维缺口)。
     */
    void suspendInstance(String processInstanceId, String reason);

    /** 恢复已挂起的流程实例(activateProcessInstanceById) */
    void activateInstance(String processInstanceId, String reason);

    /**
     * 重试/恢复流程实例:
     * 1) 挂起态先自动恢复; 2) 重试失败作业(DeadLetterJob); 3) 可选活动节点回退/跳转(changeActivityState)。
     * 不代替人工审批: 无失败作业且未指定目标节点时仅做恢复与审计, 返回当前活动任务供办理。
     *
     * @param targetActivityId 可选目标 BPMN 活动 ID(如 userTask 的 taskDefinitionKey), 用于回退/跳转
     * @param comment           运维意见
     */
    Map<String, Object> retryInstance(String processInstanceId, String targetActivityId, String comment);

    /** 审批记录列表(按实例) */
    List<WfApprovalRecord> records(String processInstanceId);
}
