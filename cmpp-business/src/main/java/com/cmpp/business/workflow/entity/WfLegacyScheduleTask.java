package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 旧定时调度任务归档实体 (表 wf_legacy_schedule_task)
 * <p>
 * 开发者: licx 2026-12 阶段6
 * 来源: 旧库 cmpp_task(477 条)。注意: 这是 Quartz 风格定时调度任务(含 cron/重复次数/脚本),
 * 并非人工审批流程实例; 阶段6 仅只读归档, 调度运行时重建划归阶段9。
 *
 * @author licx
 */
@Data
@TableName("wf_legacy_schedule_task")
public class WfLegacyScheduleTask {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Integer legacyId;
    private String taskName;
    private String taskGroup;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime nextFireTime;

    private Integer repeatCount;
    private Integer runCount;
    private Integer repeatInterval;
    /** cron 表达式 */
    private String exp;
    private Integer status;
    private String script;
    private Integer type;
    private Integer nodeId;
    private String creator;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastModifyTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime importTime;

    private Long createBy;
    private Long updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
    private Integer deleted;
}
