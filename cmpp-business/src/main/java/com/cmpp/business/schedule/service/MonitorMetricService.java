package com.cmpp.business.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.common.result.PageResult;
import com.cmpp.business.schedule.entity.MonitorMetricLog;
import com.cmpp.business.schedule.mapper.MonitorMetricLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 监控指标服务(阶段9a)。
 * <p>开发者: licx 2026-12。查询迁移自旧 cmpp_monitor_log 的时序指标, 提供明细分页、
 * 指标名清单、趋势最近点与批量幂等导入。</p>
 *
 * @author licx
 */
@Service
@RequiredArgsConstructor
public class MonitorMetricService {

    private final MonitorMetricLogMapper metricMapper;

    public PageResult<MonitorMetricLog> page(long pageNum, long pageSize, String metricName) {
        Page<MonitorMetricLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<MonitorMetricLog> qw = new LambdaQueryWrapper<>();
        if (metricName != null && !metricName.isBlank()) {
            qw.eq(MonitorMetricLog::getMetricName, metricName);
        }
        qw.orderByDesc(MonitorMetricLog::getIssueDate);
        metricMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    /** 全部指标名(去重, 下拉用)。 */
    public List<String> names() {
        List<MonitorMetricLog> all = metricMapper.selectList(
                new LambdaQueryWrapper<MonitorMetricLog>().select(MonitorMetricLog::getMetricName).groupBy(MonitorMetricLog::getMetricName));
        List<String> names = new ArrayList<>();
        for (MonitorMetricLog m : all) {
            if (m.getMetricName() != null) {
                names.add(m.getMetricName());
            }
        }
        return names;
    }

    /** 某指标最近 limit 个采样点(按时间升序返回, 便于前端画图)。 */
    public List<MonitorMetricLog> trend(String metricName, int limit) {
        int safe = Math.max(10, Math.min(limit, 1000));
        Page<MonitorMetricLog> page = new Page<>(1, safe);
        LambdaQueryWrapper<MonitorMetricLog> qw = new LambdaQueryWrapper<>();
        if (metricName != null && !metricName.isBlank()) {
            qw.eq(MonitorMetricLog::getMetricName, metricName);
        }
        qw.orderByDesc(MonitorMetricLog::getIssueDate);
        metricMapper.selectPage(page, qw);
        List<MonitorMetricLog> records = new ArrayList<>(page.getRecords());
        java.util.Collections.reverse(records);
        return records;
    }

    /** 批量幂等导入(按 legacy_id 去重; 无 legacy_id 直接插入)。 */
    public Map<String, Object> importMetrics(List<MonitorMetricLog> items) {
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (items != null) {
            for (MonitorMetricLog item : items) {
                try {
                    if (item.getMetricName() == null || item.getIssueDate() == null) {
                        failed++;
                        continue;
                    }
                    if (item.getSource() == null) {
                        item.setSource("legacy");
                    }
                    if (item.getCreateTime() == null) {
                        item.setCreateTime(LocalDateTime.now());
                    }
                    if (item.getLegacyId() != null && !item.getLegacyId().isBlank()) {
                        Long exists = metricMapper.selectCount(new LambdaQueryWrapper<MonitorMetricLog>()
                                .eq(MonitorMetricLog::getLegacyId, item.getLegacyId()));
                        if (exists != null && exists > 0) {
                            updated++;
                            continue;
                        }
                    }
                    metricMapper.insert(item);
                    created++;
                } catch (Exception e) {
                    failed++;
                    if (errors.size() < 20) {
                        errors.add(e.getMessage());
                    }
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", items == null ? 0 : items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        return result;
    }
}
