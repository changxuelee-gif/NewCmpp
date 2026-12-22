package com.cmpp.common.exception;

import com.cmpp.common.result.ResultCode;
import lombok.Getter;

/**
 * 业务异常
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 业务代码中抛出, 由 cmpp-framework 的 GlobalExceptionHandler 统一转成 Result。
 */
@Getter
public class BusinessException extends RuntimeException {

    private final Integer code;

    /** 可选结构化数据(如表单字段级校验错误列表), 由全局异常处理器透传到 Result.data */
    private Object data;

    public BusinessException(String message) {
        super(message);
        this.code = ResultCode.ERROR.getCode();
    }

    public BusinessException(Integer code, String message) {
        super(message);
        this.code = code;
    }

    public BusinessException(ResultCode resultCode) {
        super(resultCode.getMessage());
        this.code = resultCode.getCode();
    }

    public BusinessException(ResultCode resultCode, String message) {
        super(message);
        this.code = resultCode.getCode();
    }

    /** 附加结构化数据并返回自身, 便于链式抛出: throw new BusinessException(...).withData(errors) */
    public BusinessException withData(Object data) {
        this.data = data;
        return this;
    }
}
