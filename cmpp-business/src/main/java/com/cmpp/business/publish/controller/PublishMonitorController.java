package com.cmpp.business.publish.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.publish.entity.PageAccessLog;
import com.cmpp.business.publish.service.PageDefService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 动态发布-运行监控(阶段8)。
 * <p>开发者: licx 2026-12。缓存快照/手动清缓存、前台访问日志分页、PV/耗时/缓存命中率统计。
 * 对应旧 cmpp_dynpagestatus 访问监控与 dynStatus 图表(旧表为空, 新运行时主动落库)。</p>
 *
 * @author licx
 */
@Tag(name = "动态发布-运行监控")
@RestController
@RequestMapping("/api/v1/publish/monitor")
@RequiredArgsConstructor
public class PublishMonitorController {

    private final PageDefService pageService;

    @Operation(summary = "缓存快照(条目/剩余TTL/命中次数)")
    @GetMapping("/cache")
    @SaCheckPermission("publish:monitor:view")
    public Result<List<Map<String, Object>>> cache() {
        return Result.ok(pageService.cacheSnapshot());
    }

    @Operation(summary = "清空全部页面缓存")
    @PostMapping("/cache/evict")
    @SaCheckPermission("publish:page:cache")
    public Result<Integer> evictAll() {
        return Result.ok(pageService.evictAll());
    }

    @Operation(summary = "前台访问日志分页")
    @GetMapping("/access-log/page")
    @SaCheckPermission("publish:monitor:view")
    public Result<PageResult<PageAccessLog>> accessLogPage(@RequestParam(defaultValue = "1") long pageNum,
                                                           @RequestParam(defaultValue = "10") long pageSize,
                                                           @RequestParam(required = false) Long pageId,
                                                           @RequestParam(required = false) String pageCode) {
        return Result.ok(pageService.accessLogPage(pageNum, pageSize, pageId, pageCode));
    }

    @Operation(summary = "访问统计(PV/今日PV/平均耗时/缓存命中率/近7天趋势)")
    @GetMapping("/access-stats")
    @SaCheckPermission("publish:monitor:view")
    public Result<Map<String, Object>> accessStats() {
        return Result.ok(pageService.accessStats());
    }
}
