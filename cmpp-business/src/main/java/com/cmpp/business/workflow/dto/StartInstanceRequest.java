package com.cmpp.business.workflow.dto;

import lombok.Data;

import java.util.Map;

/**
 * 发起流程实例请求 (licx 2026-12 阶段2)
 *
 * @author licx
 */
@Data
public class StartInstanceRequest {

    /** 流程定义 key(如 employee_approval) */
    private String processKey;

    /** 业务键(如表单数据 ID / 内容 ID) */
    private String businessKey;

    /** 绑定的表单定义 ID(可选, 用于业务关联) */
    private Long formId;

    /** 实例标题(可选, 便于列表展示) */
    private String title;

    /** 流程变量(可选; 后端会强制写入 assignee=当前登录用户) */
    private Map<String, Object> variables;
}
