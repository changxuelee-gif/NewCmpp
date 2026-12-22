package com.cmpp.business.schedule.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.business.schedule.entity.SchedTask;
import com.cmpp.business.schedule.entity.SchedTaskLog;
import com.cmpp.business.schedule.service.SchedTaskService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 平台支撑-定时任务调度中心(阶段9a)。
 * <p>开发者: licx 2026-12。对应旧 cmpp_task(Quartz) 的后台管理与执行,
 * 新系统改用 Spring Cron 动态调度 + 阶段7 脚本沙箱, 支持启停/立即执行/执行日志/旧归档导入。</p>
 *
 * @author licx
 */
@Tag(name = "平台支撑-定时任务调度")
@RestController
@RequestMapping("/api/v1/schedule/tasks")
@RequiredArgsConstructor
public class SchedTaskController {

    private final SchedTaskService taskService;

    @Operation(summary = "分页查询定时任务")
    @GetMapping("/page")
    @SaCheckPermission("schedule:task:list")
    public Result<PageResult<SchedTask>> page(@RequestParam(defaultValue = "1") long pageNum,
                                              @RequestParam(defaultValue = "10") long pageSize,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) Integer status,
                                              @RequestParam(required = false) String source) {
        return Result.ok(taskService.page(pageNum, pageSize, keyword, status, source));
    }

    @Operation(summary = "调度概览统计")
    @GetMapping("/stats")
    @SaCheckPermission("schedule:task:list")
    public Result<Map<String, Object>> stats() {
        return Result.ok(taskService.stats());
    }

    @Operation(summary = "任务详情")
    @GetMapping("/{id}")
    @SaCheckPermission("schedule:task:list")
    public Result<SchedTask> detail(@PathVariable Long id) {
        return Result.ok(taskService.getById(id));
    }

    @Operation(summary = "新增定时任务")
    @PostMapping
    @SaCheckPermission("schedule:task:add")
    public Result<Long> create(@RequestBody SchedTask task) {
        return Result.ok(taskService.create(task, currentUserId()));
    }

    @Operation(summary = "修改定时任务")
    @PutMapping
    @SaCheckPermission("schedule:task:edit")
    public Result<Void> update(@RequestBody SchedTask task) {
        taskService.update(task, currentUserId());
        return Result.ok();
    }

    @Operation(summary = "删除定时任务")
    @DeleteMapping("/{id}")
    @SaCheckPermission("schedule:task:remove")
    public Result<Void> remove(@PathVariable Long id) {
        taskService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "启用任务(注册 Cron 调度)")
    @PostMapping("/{id}/enable")
    @SaCheckPermission("schedule:task:edit")
    public Result<Void> enable(@PathVariable Long id) {
        taskService.enable(id);
        return Result.ok();
    }

    @Operation(summary = "停用任务(取消调度)")
    @PostMapping("/{id}/disable")
    @SaCheckPermission("schedule:task:edit")
    public Result<Void> disable(@PathVariable Long id) {
        taskService.disable(id);
        return Result.ok();
    }

    @Operation(summary = "立即手动执行一次")
    @PostMapping("/{id}/run")
    @SaCheckPermission("schedule:task:run")
    public Result<SchedTaskLog> run(@PathVariable Long id) {
        return Result.ok(taskService.runNow(id, currentUser()));
    }

    @Operation(summary = "单个任务的执行日志分页")
    @GetMapping("/{id}/logs")
    @SaCheckPermission("schedule:task:list")
    public Result<PageResult<SchedTaskLog>> taskLogs(@PathVariable Long id,
                                                      @RequestParam(defaultValue = "1") long pageNum,
                                                      @RequestParam(defaultValue = "10") long pageSize) {
        return Result.ok(taskService.logsPage(id, pageNum, pageSize));
    }

    @Operation(summary = "全部任务执行日志分页")
    @GetMapping("/logs/page")
    @SaCheckPermission("schedule:task:list")
    public Result<PageResult<SchedTaskLog>> allLogs(@RequestParam(defaultValue = "1") long pageNum,
                                                    @RequestParam(defaultValue = "10") long pageSize,
                                                    @RequestParam(required = false) Long taskId) {
        return Result.ok(taskService.logsPage(taskId, pageNum, pageSize));
    }

    @Operation(summary = "从阶段6旧归档(wf_legacy_schedule_task)导入为可执行任务")
    @PostMapping("/import-legacy")
    @SaCheckPermission("schedule:task:add")
    public Result<Map<String, Object>> importLegacy() {
        return Result.ok(taskService.importFromLegacyArchive());
    }

    private Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }

    private String currentUser() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
