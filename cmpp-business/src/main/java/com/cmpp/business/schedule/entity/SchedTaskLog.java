package com.cmpp.business.schedule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 定时任务执行日志实体(阶段9a)。对应表 sched_task_log。
 * <p>开发者: licx 2026-12。每次调度/手动执行写一条, 记录触发方式、状态、耗时、结果与异常。</p>
 *
 * @author licx
 */
@Data
@TableName("sched_task_log")
public class SchedTaskLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long taskId;

    private String taskName;

    /** manual=手动 schedule=调度 */
    private String triggerType;

    /** running / success / failed */
    private String status;

    private LocalDateTime startTime;
    private LocalDateTime endTime;

    private Long costMs;

    private String resultText;

    private String errorMessage;

    private String operator;
}
