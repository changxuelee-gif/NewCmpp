package com.cmpp.business.schedule.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.schedule.entity.MonitorMetricLog;
import com.cmpp.business.schedule.service.MonitorMetricService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 平台支撑-监控指标(阶段9a)。
 * <p>开发者: licx 2026-12。对应旧 cmpp_monitor_log(13721 条采样) 的查询与迁移导入,
 * 提供指标明细分页、指标名清单、趋势最近点。</p>
 *
 * @author licx
 */
@Tag(name = "平台支撑-监控指标")
@RestController
@RequestMapping("/api/v1/schedule/metrics")
@RequiredArgsConstructor
public class MonitorMetricController {

    private final MonitorMetricService metricService;

    @Operation(summary = "监控指标明细分页")
    @GetMapping("/page")
    @SaCheckPermission("schedule:monitor:view")
    public Result<PageResult<MonitorMetricLog>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                     @RequestParam(defaultValue = "10") long pageSize,
                                                     @RequestParam(required = false) String metricName) {
        return Result.ok(metricService.page(pageNum, pageSize, metricName));
    }

    @Operation(summary = "全部指标名(去重)")
    @GetMapping("/names")
    @SaCheckPermission("schedule:monitor:view")
    public Result<List<String>> names() {
        return Result.ok(metricService.names());
    }

    @Operation(summary = "某指标最近采样点(升序, 供趋势图)")
    @GetMapping("/trend")
    @SaCheckPermission("schedule:monitor:view")
    public Result<List<MonitorMetricLog>> trend(@RequestParam(required = false) String metricName,
                                                @RequestParam(defaultValue = "100") int limit) {
        return Result.ok(metricService.trend(metricName, limit));
    }

    @Operation(summary = "监控指标批量迁移导入(幂等)")
    @PostMapping("/import")
    @SaCheckPermission("schedule:monitor:view")
    public Result<Map<String, Object>> importMetrics(@RequestBody Map<String, List<MonitorMetricLog>> body) {
        return Result.ok(metricService.importMetrics(body == null ? null : body.get("items")));
    }
}
