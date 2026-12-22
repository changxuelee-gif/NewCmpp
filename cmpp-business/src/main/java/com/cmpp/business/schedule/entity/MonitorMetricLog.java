package com.cmpp.business.schedule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 监控指标时序日志实体(阶段9a)。对应表 monitor_metric_log。
 * <p>开发者: licx 2026-12。迁移旧 cmpp_monitor_log(taskName=指标名, result=数值, issueDate=采样时间)。</p>
 *
 * @author licx
 */
@Data
@TableName("monitor_metric_log")
public class MonitorMetricLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 指标名(旧 taskName) */
    private String metricName;

    /** 指标值(旧 result) */
    private BigDecimal metricValue;

    /** 采样时间(旧 issueDate) */
    private LocalDateTime issueDate;

    private String details;

    /** legacy / manual */
    private String source;

    /** 旧 cmpp_monitor_log.id */
    private String legacyId;

    private LocalDateTime createTime;
}
