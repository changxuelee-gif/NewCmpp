package com.cmpp.business.workflow.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.workflow.entity.WfLegacyArchive;
import com.cmpp.business.workflow.entity.WfLegacyProcessDef;
import com.cmpp.business.workflow.entity.WfLegacyScheduleTask;
import com.cmpp.business.workflow.entity.WfLegacySystemTask;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.service.WorkflowStage6Service;
import com.cmpp.business.workflow.service.WorkflowTaskExtService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 工作流阶段6 增强接口 (licx 2026-12)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 覆盖: 候选组/候选人待办、认领/转办/委派/会签进度、定义停用启用删除、
 *       旧工作流(12 套定义/调度/系统任务/附属表)归档导入与查询、按表单数据发起审批。
 * 日常任务操作(认领/转办/委派/发起)登录即可; 管理类与归档导入需对应权限。
 *
 * @author licx
 */
@Tag(name = "工作流阶段6增强")
@RestController
@RequestMapping("/api/v1/workflow")
@RequiredArgsConstructor
public class WorkflowStage6Controller {

    private final WorkflowTaskExtService taskExtService;
    private final WorkflowStage6Service stage6Service;

    // ==================== 任务运行时增强 ====================

    @Operation(summary = "增强待办(assignee+候选用户+候选组, 含会签进度)")
    @GetMapping("/tasks/todo-enhanced")
    public Result<List<Map<String, Object>>> todoEnhanced() {
        return Result.ok(taskExtService.todoEnhanced());
    }

    @Operation(summary = "认领候选任务")
    @PostMapping("/tasks/{taskId}/claim")
    public Result<Void> claim(@PathVariable String taskId) {
        taskExtService.claim(taskId);
        return Result.ok();
    }

    @Operation(summary = "取消认领(释放回候选池)")
    @PostMapping("/tasks/{taskId}/unclaim")
    public Result<Void> unclaim(@PathVariable String taskId) {
        taskExtService.unclaim(taskId);
        return Result.ok();
    }

    @Operation(summary = "转办任务给目标用户")
    @PostMapping("/tasks/{taskId}/transfer")
    public Result<Map<String, Object>> transfer(@PathVariable String taskId, @RequestBody Map<String, Object> body) {
        return Result.ok("转办成功",
                taskExtService.transfer(taskId, str(body, "targetUserId"), str(body, "comment")));
    }

    @Operation(summary = "委派任务给目标用户(办理后可归还)")
    @PostMapping("/tasks/{taskId}/delegate")
    public Result<Map<String, Object>> delegate(@PathVariable String taskId, @RequestBody Map<String, Object> body) {
        return Result.ok("委派成功",
                taskExtService.delegate(taskId, str(body, "targetUserId"), str(body, "comment")));
    }

    @Operation(summary = "委派归还(被委派人办理完成后归还委托人)")
    @PostMapping("/tasks/{taskId}/resolve")
    public Result<Void> resolve(@PathVariable String taskId, @RequestBody(required = false) Map<String, Object> body) {
        taskExtService.resolve(taskId, body == null ? null : str(body, "comment"));
        return Result.ok();
    }

    @Operation(summary = "流程实例/任务运行时事件日志")
    @GetMapping("/tasks/events")
    public Result<List<com.cmpp.business.workflow.entity.WfEventLog>> events(
            @RequestParam(required = false) String processInstanceId,
            @RequestParam(required = false) String taskId) {
        return Result.ok(taskExtService.events(processInstanceId, taskId));
    }

    // ==================== 流程定义生命周期 ====================

    @Operation(summary = "停用流程定义(挂起实例)")
    @PostMapping("/definitions/{key}/suspend")
    @SaCheckPermission("workflow:def:deploy")
    public Result<WfProcessExt> suspend(@PathVariable String key) {
        return Result.ok("已停用", stage6Service.suspendDefinition(key));
    }

    @Operation(summary = "启用流程定义(激活)")
    @PostMapping("/definitions/{key}/activate")
    @SaCheckPermission("workflow:def:deploy")
    public Result<WfProcessExt> activate(@PathVariable String key) {
        return Result.ok("已启用", stage6Service.activateDefinition(key));
    }

    @Operation(summary = "删除流程部署(cascade=true 级联删除运行实例)")
    @DeleteMapping("/definitions/{processDefinitionId}")
    @SaCheckPermission("workflow:def:deploy")
    public Result<Void> deleteDefinition(@PathVariable String processDefinitionId,
                                         @RequestParam(defaultValue = "false") boolean cascade) {
        stage6Service.deleteDefinition(processDefinitionId, cascade);
        return Result.ok();
    }

    // ==================== 绑定表单发起 ====================

    @Operation(summary = "按表单数据发起绑定流程(业务键=form_data.id)")
    @PostMapping("/instances/start-by-form")
    public Result<String> startByForm(@RequestBody Map<String, Object> body) {
        Object fid = body.get("formDataId");
        if (fid == null) {
            return Result.fail("formDataId 不能为空");
        }
        Long formDataId = Long.valueOf(String.valueOf(fid));
        String title = str(body, "title");
        return Result.ok("发起成功", stage6Service.startByFormData(formDataId, title));
    }

    @Operation(summary = "流程实例详情(附带绑定表单定义与数据)")
    @GetMapping("/instances/{id}/detail-with-form")
    @SaCheckPermission("workflow:instance:list")
    public Result<Map<String, Object>> detailWithForm(@PathVariable String id) {
        return Result.ok(stage6Service.instanceDetailWithForm(id));
    }

    // ==================== 旧工作流归档导入 ====================

    @Operation(summary = "导入旧 cmpp_wf_process_def(归档, deploy=true 同时部署迁移 BPMN)")
    @SuppressWarnings("unchecked")
    @PostMapping("/definitions/import-legacy")
    @SaCheckPermission("workflow:def:deploy")
    public Result<Map<String, Object>> importLegacyDefs(@RequestBody Map<String, Object> body) {
        boolean deploy = Boolean.TRUE.equals(body.get("deploy"));
        List<Map<String, Object>> items = (List<Map<String, Object>>) body.getOrDefault("items", List.of());
        return Result.ok("导入完成", stage6Service.importLegacyDefs(deploy, items));
    }

    @Operation(summary = "导入旧 cmpp_task 定时调度任务归档")
    @SuppressWarnings("unchecked")
    @PostMapping("/legacy/schedule-tasks/import")
    @SaCheckPermission("workflow:legacy:import")
    public Result<Map<String, Object>> importScheduleTasks(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) body.getOrDefault("items", List.of());
        return Result.ok("导入完成", stage6Service.importScheduleTasks(items));
    }

    @Operation(summary = "导入旧 cmpp_systask 后台异步任务归档")
    @SuppressWarnings("unchecked")
    @PostMapping("/legacy/system-tasks/import")
    @SaCheckPermission("workflow:legacy:import")
    public Result<Map<String, Object>> importSystemTasks(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) body.getOrDefault("items", List.of());
        return Result.ok("导入完成", stage6Service.importSystemTasks(items));
    }

    @Operation(summary = "导入旧工作流附属表通用 JSON 归档(活动/插件/状态/上下文)")
    @SuppressWarnings("unchecked")
    @PostMapping("/legacy/archives/import")
    @SaCheckPermission("workflow:legacy:import")
    public Result<Map<String, Object>> importArchives(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) body.getOrDefault("items", List.of());
        return Result.ok("导入完成", stage6Service.importArchives(items));
    }

    // ==================== 旧工作流归档查询 ====================

    @Operation(summary = "旧流程定义归档分页")
    @GetMapping("/legacy/process-defs")
    @SaCheckPermission("workflow:legacy:list")
    public Result<PageResult<WfLegacyProcessDef>> legacyDefs(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return Result.ok(stage6Service.pageLegacyDefs(pageNum, pageSize, keyword, status));
    }

    @Operation(summary = "旧定时调度任务归档分页")
    @GetMapping("/legacy/schedule-tasks")
    @SaCheckPermission("workflow:legacy:list")
    public Result<PageResult<WfLegacyScheduleTask>> scheduleTasks(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return Result.ok(stage6Service.pageScheduleTasks(pageNum, pageSize, keyword, status));
    }

    @Operation(summary = "旧后台异步任务归档分页")
    @GetMapping("/legacy/system-tasks")
    @SaCheckPermission("workflow:legacy:list")
    public Result<PageResult<WfLegacySystemTask>> systemTasks(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return Result.ok(stage6Service.pageSystemTasks(pageNum, pageSize, keyword, status));
    }

    @Operation(summary = "旧工作流附属表 JSON 归档分页")
    @GetMapping("/legacy/archives")
    @SaCheckPermission("workflow:legacy:list")
    public Result<PageResult<WfLegacyArchive>> archives(
            @RequestParam(required = false) String legacyTable,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.ok(stage6Service.pageArchives(legacyTable, pageNum, pageSize));
    }

    private String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? null : String.valueOf(v);
    }
}
