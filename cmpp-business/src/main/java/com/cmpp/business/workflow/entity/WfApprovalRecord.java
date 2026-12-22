package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工作流审批流转记录实体 (表 wf_approval_record)
 * <p>
 * 开发者: licx 2026-12 阶段2
 * 每次同意/驳回/终止落一条, 供前端审批时间线与审计查询。
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_approval_record")
public class WfApprovalRecord extends BaseEntity {

    /** Flowable 流程实例 ID */
    private String processInstanceId;

    /** Flowable 任务 ID */
    private String taskId;

    /** 审批节点名称 */
    private String taskName;

    /** 流程定义 ID */
    private String processDefId;

    /** 业务键(如 form_data.id / content.id) */
    private String businessKey;

    /** 审批人 ID(Sa-Token 登录 ID) */
    private String approverId;

    /** 审批人姓名(冗余展示) */
    private String approverName;

    /** 动作: APPROVE 同意 / REJECT 驳回 / TERMINATE 终止 */
    private String action;

    /** 审批意见 */
    private String comment;
}
