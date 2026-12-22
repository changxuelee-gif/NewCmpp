package com.cmpp.business.workflow.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.workflow.dto.CompleteTaskRequest;
import com.cmpp.business.workflow.dto.StartInstanceRequest;
import com.cmpp.business.workflow.entity.WfApprovalRecord;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.service.WorkflowService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 审核工作流接口 (阶段2, Flowable 7; 阶段4 细粒度权限)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 前缀 /api/v1/workflow; 管理类操作需权限, 发起/待办/办理等日常业务操作登录即可。
 *
 * @author licx
 */
@Tag(name = "审核工作流")
@RestController
@RequestMapping("/api/v1/workflow")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowService workflowService;

    @Operation(summary = "流程定义分页")
    @GetMapping("/definitions/page")
    @SaCheckPermission("workflow:def:list")
    public Result<PageResult<WfProcessExt>> definitionsPage(@RequestParam(defaultValue = "1") long pageNum,
                                                             @RequestParam(defaultValue = "10") long pageSize,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(required = false) Long nodeId) {
        // 阶段14f: nodeId 可选节点过滤(节点访问授权 + data_scope 行级隔离在 Service 内收口)
        return Result.ok(workflowService.pageDefinitions(pageNum, pageSize, keyword, nodeId));
    }

    @Operation(summary = "流程定义列表(发起下拉)")
    @GetMapping("/definitions")
    @SaCheckPermission("workflow:def:list")
    public Result<List<WfProcessExt>> definitions() {
        return Result.ok(workflowService.listDefinitions());
    }

    @Operation(summary = "部署 BPMN XML 流程定义")
    @PostMapping("/definitions/deploy")
    @SaCheckPermission("workflow:def:deploy")
    public Result<WfProcessExt> deploy(@RequestBody Map<String, String> body) {
        return Result.ok("部署成功", workflowService.deployDefinition(body.get("name"), body.get("key"), body.get("xml")));
    }

    @Operation(summary = "读取流程定义 BPMN XML(设计器回显)")
    @GetMapping("/definitions/{processDefinitionId}/xml")
    @SaCheckPermission("workflow:def:list")
    public Result<String> definitionXml(@PathVariable String processDefinitionId) {
        return Result.ok(workflowService.getDefinitionXml(processDefinitionId));
    }

    @Operation(summary = "流程版本历史(按 key 查全部版本)")
    @GetMapping("/definitions/{key}/versions")
    @SaCheckPermission("workflow:def:list")
    public Result<List<Map<String, Object>>> definitionVersions(@PathVariable String key) {
        return Result.ok(workflowService.listVersions(key));
    }

    @Operation(summary = "回滚流程到指定版本(旧 XML 重新部署为最新版)")
    @PostMapping("/definitions/{key}/rollback/{version}")
    @SaCheckPermission("workflow:def:rollback")
    public Result<WfProcessExt> rollbackVersion(@PathVariable String key, @PathVariable int version) {
        return Result.ok("已回滚并重新部署为最新版本", workflowService.rollbackVersion(key, version));
    }

    @Operation(summary = "绑定表单/所属节点到流程定义")
    @PutMapping("/definitions/{key}/binding")
    @SaCheckPermission("workflow:def:bind")
    public Result<WfProcessExt> bindForm(@PathVariable String key, @RequestBody Map<String, Object> body) {
        Long formId = body.get("formId") == null ? null : Long.valueOf(String.valueOf(body.get("formId")));
        Long nodeId = body.get("nodeId") == null ? null : Long.valueOf(String.valueOf(body.get("nodeId")));
        return Result.ok("绑定成功", workflowService.bindForm(key, formId, nodeId));
    }

    @Operation(summary = "发起流程实例(业务用户登录即可)")
    @PostMapping("/instances/start")
    public Result<String> start(@RequestBody StartInstanceRequest request) {
        return Result.ok("发起成功", workflowService.startInstance(request));
    }

    @Operation(summary = "流程实例分页(运行中+已结束)")
    @GetMapping("/instances/page")
    @SaCheckPermission("workflow:instance:list")
    public Result<PageResult<Map<String, Object>>> instancesPage(@RequestParam(defaultValue = "1") long pageNum,
                                                                  @RequestParam(defaultValue = "10") long pageSize,
                                                                  @RequestParam(required = false) String keyword,
                                                                  @RequestParam(required = false) Long nodeId) {
        // 阶段14e: nodeId 可选节点过滤(节点访问授权 + data_scope 行级隔离在 Service 内收口)
        return Result.ok(workflowService.pageInstances(pageNum, pageSize, keyword, nodeId));
    }

    @Operation(summary = "流程实例详情(当前任务+审批记录+变量)")
    @GetMapping("/instances/{id}")
    @SaCheckPermission("workflow:instance:list")
    public Result<Map<String, Object>> instanceDetail(@PathVariable String id) {
        return Result.ok(workflowService.instanceDetail(id));
    }

    @Operation(summary = "终止流程实例")
    @PostMapping("/instances/{id}/terminate")
    @SaCheckPermission("workflow:instance:terminate")
    public Result<Void> terminate(@PathVariable String id, @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? "管理员终止" : body.getOrDefault("reason", "管理员终止");
        workflowService.terminateInstance(id, reason);
        return Result.ok();
    }

    @Operation(summary = "挂起流程实例(阶段14c, 挂起后任务不可办理, 可恢复)")
    @PostMapping("/instances/{id}/suspend")
    @SaCheckPermission("workflow:instance:terminate")
    public Result<String> suspendInstance(@PathVariable String id, @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? "管理员挂起" : body.getOrDefault("reason", "管理员挂起");
        workflowService.suspendInstance(id, reason);
        return Result.ok("已挂起");
    }

    @Operation(summary = "恢复流程实例(阶段14c)")
    @PostMapping("/instances/{id}/activate")
    @SaCheckPermission("workflow:instance:terminate")
    public Result<String> activateInstance(@PathVariable String id, @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? "管理员恢复" : body.getOrDefault("reason", "管理员恢复");
        workflowService.activateInstance(id, reason);
        return Result.ok("已恢复");
    }

    @Operation(summary = "重试流程实例(阶段14c: 自动恢复+失败作业重试+可选活动回退/跳转)")
    @PostMapping("/instances/{id}/retry")
    @SaCheckPermission("workflow:instance:terminate")
    public Result<Map<String, Object>> retryInstance(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        String targetActivityId = body == null ? null : String.valueOf(body.getOrDefault("targetActivityId", "")).trim();
        if (targetActivityId.isEmpty() || "null".equals(targetActivityId)) {
            targetActivityId = null;
        }
        String comment = body == null ? null : (body.get("comment") == null ? null : String.valueOf(body.get("comment")));
        return Result.ok("重试完成", workflowService.retryInstance(id, targetActivityId, comment));
    }

    @Operation(summary = "当前用户待办任务(登录即可)")
    @GetMapping("/tasks/todo")
    public Result<List<Map<String, Object>>> todo() {
        return Result.ok(workflowService.todoTasks());
    }

    @Operation(summary = "当前用户已办任务(登录即可)")
    @GetMapping("/tasks/done")
    public Result<List<Map<String, Object>>> done() {
        return Result.ok(workflowService.doneTasks());
    }

    @Operation(summary = "办理任务(同意/驳回, 登录即可)")
    @PostMapping("/tasks/{taskId}/complete")
    public Result<Map<String, Object>> complete(@PathVariable String taskId,
                                                 @RequestBody CompleteTaskRequest request) {
        return Result.ok("办理成功", workflowService.completeTask(taskId, request));
    }

    @Operation(summary = "流程实例审批记录")
    @GetMapping("/instances/{id}/records")
    @SaCheckPermission("workflow:instance:list")
    public Result<List<WfApprovalRecord>> records(@PathVariable String id) {
        return Result.ok(workflowService.records(id));
    }
}
