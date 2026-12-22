package com.cmpp.business.runtimecompat.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

/**
 * 代理转发结果(阶段14b)。body 为原始字节(旧 jhtml 透传用), 不参与 JSON 序列化;
 * 管理端/新 REST 用 bodyPreview 文本预览。
 *
 * @author licx
 */
@Data
public class ProxyResult {

    /** 目标响应状态码; 本地拦截/异常时为 0 */
    private int statusCode;

    /** 目标 Content-Type */
    private String contentType;

    /** 原始响应字节(旧 jhtml/image 透传) */
    @JsonIgnore
    private byte[] body;

    /** 响应字节数 */
    private long bytes;

    /** 耗时毫秒 */
    private long costMs;

    /** 最终 URL(重定向后) */
    private String finalUrl;

    /** PASS / BLOCK / FAIL */
    private String result;

    /** 拦截或异常原因 */
    private String blockedReason;

    /** 是否因超过 maxBytes 被截断/拒绝 */
    private boolean truncated;

    /** 文本预览(前 500 字符) */
    private String bodyPreview;
}
