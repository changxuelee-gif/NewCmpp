package com.cmpp.business.subscription.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.subscription.entity.SubPushLog;
import com.cmpp.business.subscription.entity.SubSubscription;
import com.cmpp.business.subscription.service.SubPushService;
import com.cmpp.business.subscription.service.SubSubscriptionService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 数据订阅-订阅管理与运行时(阶段 9b-4, 对齐旧 SourceAction 订阅段 + SubscribeHandler/DataReplay)。
 *
 * @author licx 2026-12
 */
@Tag(name = "数据订阅-订阅与推送(9b-4)")
@RestController
@RequestMapping("/api/v1/sub/subscriptions")
@RequiredArgsConstructor
public class SubSubscriptionController {

    private final SubSubscriptionService subscriptionService;
    private final SubPushService pushService;

    @Operation(summary = "订阅分页")
    @GetMapping("/page")
    @SaCheckPermission("sub:source:list")
    public Result<PageResult<SubSubscription>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) Integer status) {
        return Result.ok(subscriptionService.page(pageNum, pageSize, keyword, sourceId, status));
    }

    @Operation(summary = "某数据源下订阅列表(含推送统计)")
    @GetMapping("/by-source")
    @SaCheckPermission("sub:source:list")
    public Result<List<Map<String, Object>>> bySource(@RequestParam Long sourceId) {
        return Result.ok(subscriptionService.listBySource(sourceId));
    }

    @Operation(summary = "订阅详情(含脚本正文)")
    @GetMapping("/{id}")
    @SaCheckPermission("sub:source:list")
    public Result<SubSubscription> detail(@PathVariable Long id) {
        return Result.ok(subscriptionService.detail(id));
    }

    @Operation(summary = "新建订阅")
    @PostMapping
    @SaCheckPermission("sub:sub:add")
    public Result<SubSubscription> create(@RequestBody SubSubscription body) {
        return Result.ok(subscriptionService.create(body));
    }

    @Operation(summary = "修改订阅(含脚本)")
    @PutMapping("/{id}")
    @SaCheckPermission("sub:sub:edit")
    public Result<Void> update(@PathVariable Long id, @RequestBody SubSubscription body) {
        subscriptionService.update(id, body);
        return Result.ok();
    }

    @Operation(summary = "删除订阅")
    @DeleteMapping("/{id}")
    @SaCheckPermission("sub:sub:remove")
    public Result<Void> delete(@PathVariable Long id) {
        subscriptionService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "切换订阅状态(0正常/1待审核/2停止/3脚本错误/4推送错误/5错误中止)")
    @PutMapping("/{id}/status")
    @SaCheckPermission("sub:sub:status")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Integer status = body == null ? null : Integer.valueOf(String.valueOf(body.get("status")));
        subscriptionService.updateStatus(id, status);
        return Result.ok();
    }

    @Operation(summary = "手动测试推送(同步返回, 不污染正式状态)")
    @PostMapping("/{id}/test-push")
    @SaCheckPermission("sub:sub:push")
    public Result<Map<String, Object>> testPush(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        Long recordId = body == null || body.get("recordId") == null ? null
                : Long.valueOf(String.valueOf(body.get("recordId")));
        @SuppressWarnings("unchecked")
        Map<String, Object> mockData = body == null ? null : (Map<String, Object>) body.get("mockData");
        return Result.ok(pushService.testPush(id, recordId, mockData));
    }

    @Operation(summary = "启动历史数据回放(异步)")
    @PostMapping("/{id}/replay")
    @SaCheckPermission("sub:sub:push")
    public Result<Map<String, Object>> replay(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        Long startId = body == null || body.get("startId") == null ? null
                : Long.valueOf(String.valueOf(body.get("startId")));
        Long endId = body == null || body.get("endId") == null ? null
                : Long.valueOf(String.valueOf(body.get("endId")));
        return Result.ok(pushService.startReplay(id, startId, endId));
    }

    @Operation(summary = "查询回放进度")
    @GetMapping("/replay-status")
    @SaCheckPermission("sub:sub:push")
    public Result<Map<String, Object>> replayStatus(@RequestParam String replayId) {
        return Result.ok(pushService.replayStatus(replayId));
    }

    @Operation(summary = "推送审计日志分页")
    @GetMapping("/push-logs/page")
    @SaCheckPermission("sub:pushlog:list")
    public Result<PageResult<SubPushLog>> pushLogs(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Long subscriptionId,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) String status) {
        return Result.ok(pushService.pageLogs(pageNum, pageSize, subscriptionId, sourceId, status));
    }
}
