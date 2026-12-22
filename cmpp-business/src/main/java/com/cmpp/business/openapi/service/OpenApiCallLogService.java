package com.cmpp.business.openapi.service;

import com.cmpp.business.openapi.entity.OpenApiCallLog;
import com.cmpp.common.result.PageResult;

/**
 * 开放接口调用审计日志服务(阶段 9b-3)。
 *
 * @author licx
 */
public interface OpenApiCallLogService {

    /** 记录一次调用(内部吞异常, 不影响接口主流程) */
    void record(OpenApiCallLog logEntry);

    PageResult<OpenApiCallLog> page(long pageNum, long pageSize, Long interfaceId, String status);
}
