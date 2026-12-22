package com.cmpp.common.result;

import lombok.Getter;

/**
 * 统一错误码枚举
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 分段约定(与总体方案 7.1 一致):
 * 1xxxx 认证授权; 2xxxx 表单内容; 3xxxx 工作流; 4xxxx 脚本;
 * 5xxxx 发布搜索; 6xxxx 资源图片; 7xxxx 系统监控; 9xxxx 通用/兜底。
 */
@Getter
public enum ResultCode {

    SUCCESS(0, "成功"),

    // 1xxxx 认证授权
    UNAUTHORIZED(10001, "未登录或登录已过期"),
    TOKEN_INVALID(10002, "登录凭证无效"),
    FORBIDDEN(10003, "没有访问权限"),
    LOGIN_FAILED(10004, "用户名或密码错误"),
    CAPTCHA_ERROR(10005, "验证码错误或已过期"),
    ACCOUNT_DISABLED(10006, "账号已被停用"),

    // 2xxxx 表单内容
    FORM_NOT_FOUND(20001, "表单定义不存在"),
    FORM_DATA_NOT_FOUND(20002, "表单数据不存在"),
    CONTENT_NOT_FOUND(20003, "内容不存在"),
    CONTENT_STATUS_INVALID(20004, "内容当前状态不允许该操作"),
    FORM_DATA_INVALID(20005, "表单数据校验未通过"),
    FORM_DESIGN_EMPTY(20006, "表单设计为空, 请先添加字段"),

    // 3xxxx 工作流(阶段2)
    WF_DEFINITION_NOT_FOUND(30001, "流程定义不存在"),
    WF_INSTANCE_NOT_FOUND(30002, "流程实例不存在"),
    WF_TASK_NOT_FOUND(30003, "待办任务不存在或已处理"),
    WF_TASK_NOT_ASSIGNEE(30004, "该任务不属于当前登录用户"),
    WF_INSTANCE_FINISHED(30005, "流程实例已结束, 不能再操作"),
    WF_DEPLOY_FAILED(30006, "流程部署失败"),

    // 5xxxx 发布搜索
    PUBLISH_FAILED(50001, "发布失败"),

    // 6xxxx 资源图片
    FILE_UPLOAD_FAILED(60001, "文件上传失败"),
    FILE_NOT_FOUND(60002, "文件不存在"),

    // 7xxxx 系统
    NODE_NOT_FOUND(70001, "频道节点不存在"),

    // 9xxxx 通用
    PARAM_ERROR(90001, "参数校验失败"),
    ERROR(99999, "系统繁忙, 请稍后再试");

    private final Integer code;
    private final String message;

    ResultCode(Integer code, String message) {
        this.code = code;
        this.message = message;
    }
}
