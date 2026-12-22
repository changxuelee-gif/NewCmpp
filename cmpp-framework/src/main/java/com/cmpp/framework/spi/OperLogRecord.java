package com.cmpp.framework.spi;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志记录载体(framework 层定义, 由 system 模块实现落库)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
public class OperLogRecord {

    /** 模块标题 */
    private String title;
    /** 业务类型名 */
    private String businessType;
    /** 调用方法 类名.方法名 */
    private String method;
    /** HTTP 方法 */
    private String requestMethod;
    /** 请求 URI */
    private String requestUrl;
    /** 请求参数 JSON */
    private String requestParam;
    /** 操作人 ID */
    private Long operUserId;
    /** 操作人账号 */
    private String operName;
    /** 操作 IP */
    private String operIp;
    /** 0 成功 1 失败 */
    private Integer status;
    /** 异常信息 */
    private String errorMsg;
    /** 耗时毫秒 */
    private Long costTime;
    /** 操作时间 */
    private LocalDateTime operTime;
}
