package com.cmpp.business.workflow.dto;

import lombok.Data;

import java.util.Map;

/**
 * 审批任务办理请求 (licx 2026-12 阶段2)
 *
 * @author licx
 */
@Data
public class CompleteTaskRequest {

    /** true=同意 false=驳回(驱动排他网关) */
    private Boolean approved;

    /** 审批意见 */
    private String comment;

    /** 额外流程变量(可选) */
    private Map<String, Object> variables;
}
