package com.cmpp.business.runtimecompat.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务端代理调用审计(阶段14b, 只追加)。
 *
 * @author licx
 */
@Data
@TableName("runtime_proxy_call_log")
public class ProxyCallLog {

    private Long id;
    private Long nodeId;
    private String clientIp;
    private String method;
    private String targetUrl;
    private String host;
    private Integer statusCode;
    private Long responseBytes;
    private Long costMs;
    /** PASS / BLOCK / FAIL */
    private String result;
    private String errorMsg;
    private LocalDateTime createTime;
}
