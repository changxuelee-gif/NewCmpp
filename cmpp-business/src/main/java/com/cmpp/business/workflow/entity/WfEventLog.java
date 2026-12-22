package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作流运行时事件日志实体 (表 wf_event_log)
 * <p>
 * 开发者: licx 2026-12 阶段6
 * 记录: 流程发起、任务创建/完成、认领/取消认领、转办、委派/归还、会签、监听器回调等事件,
 * 供审批时间线与审计使用。独立映射(无 BaseEntity 审计列)。
 *
 * @author licx
 */
@Data
@TableName("wf_event_log")
public class WfEventLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String processInstanceId;
    private String taskId;
    private String taskName;
    /** START/TASK_CREATE/TASK_COMPLETE/CLAIM/UNCLAIM/TRANSFER/DELEGATE/RESOLVE/COUNTERSIGN/LISTENER */
    private String eventType;
    private String operatorId;
    private String operatorName;
    private String detail;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
