package com.cmpp.business.openapi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.openapi.entity.OpenApiCallLog;
import com.cmpp.business.openapi.mapper.OpenApiCallLogMapper;
import com.cmpp.business.openapi.service.OpenApiCallLogService;
import com.cmpp.common.result.PageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 开放接口调用审计日志服务实现(阶段 9b-3)。
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenApiCallLogServiceImpl implements OpenApiCallLogService {

    private final OpenApiCallLogMapper callLogMapper;

    @Override
    public void record(OpenApiCallLog logEntry) {
        try {
            if (logEntry.getCreateTime() == null) {
                logEntry.setCreateTime(java.time.LocalDateTime.now());
            }
            callLogMapper.insert(logEntry);
        } catch (Exception e) {
            // 审计日志失败绝不影响接口调用主流程
            log.warn("[9b-3] 调用日志落库失败: {}", e.getMessage());
        }
    }

    @Override
    public PageResult<OpenApiCallLog> page(long pageNum, long pageSize, Long interfaceId, String status) {
        LambdaQueryWrapper<OpenApiCallLog> w = new LambdaQueryWrapper<>();
        if (interfaceId != null) {
            w.eq(OpenApiCallLog::getInterfaceId, interfaceId);
        }
        if (StringUtils.hasText(status)) {
            w.eq(OpenApiCallLog::getStatus, status);
        }
        w.orderByDesc(OpenApiCallLog::getId);
        return PageResult.of(callLogMapper.selectPage(new Page<>(pageNum, pageSize), w));
    }
}
