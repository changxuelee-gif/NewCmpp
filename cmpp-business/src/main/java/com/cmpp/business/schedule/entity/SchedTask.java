package com.cmpp.business.schedule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 可执行定时任务实体(阶段9a)。
 * <p>开发者: licx 2026-12 全新重构。对应表 sched_task。
 * 与阶段6 归档表 wf_legacy_schedule_task(旧 cmpp_task 477 条只读归档)区分:
 * 本表是新系统可被 Spring 动态调度、可手动立即执行、带执行日志的运行时任务。</p>
 *
 * @author licx
 */
@Data
@TableName("sched_task")
public class SchedTask {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 任务名称 */
    private String taskName;

    /** 任务组 */
    private String taskGroup;

    /** 业务编码(唯一, 可空) */
    private String taskCode;

    /** Spring Cron 表达式(秒 分 时 日 月 周) */
    private String cronExpr;

    /** 1=脚本任务 2=内置任务(预留) */
    private Integer taskType;

    /** 绑定阶段7脚本 ID */
    private Long scriptId;

    /** 脚本源码(优先取 script_id 对应脚本, 否则用本字段) */
    private String scriptContent;

    /** 执行参数 JSON */
    private String paramsJson;

    /** 0=停用 1=启用 */
    private Integer status;

    /** 所属节点 */
    private Long nodeId;

    private LocalDateTime lastFireTime;
    private LocalDateTime nextFireTime;

    private Integer runCount;
    private Integer successCount;
    private Integer failCount;

    private String remark;

    /** manual / legacy_import */
    private String source;

    /** 旧 cmpp_task.id */
    private String legacyId;

    private Long createBy;
    private Long updateBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableLogic(value = "0", delval = "1")
    private Integer deleted;
}
