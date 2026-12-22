package com.cmpp.system.security;

import com.cmpp.framework.spi.OperLogRecorder;
import com.cmpp.framework.spi.OperLogRecord;
import com.cmpp.system.entity.SysOperLog;
import com.cmpp.system.service.SysOperLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 操作日志 SPI 实现: 把 framework 切面采集的记录写入 sys_oper_log
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OperLogRecorderImpl implements OperLogRecorder {

    private final SysOperLogService operLogService;

    @Override
    public void record(OperLogRecord r) {
        try {
            SysOperLog entity = new SysOperLog();
            entity.setTitle(r.getTitle());
            entity.setBusinessType(r.getBusinessType());
            entity.setMethod(r.getMethod());
            entity.setRequestMethod(r.getRequestMethod());
            entity.setRequestUrl(r.getRequestUrl());
            entity.setRequestParam(r.getRequestParam());
            entity.setOperUserId(r.getOperUserId());
            entity.setOperName(r.getOperName());
            entity.setOperIp(r.getOperIp());
            entity.setStatus(r.getStatus());
            entity.setErrorMsg(r.getErrorMsg());
            entity.setCostTime(r.getCostTime());
            entity.setOperTime(r.getOperTime());
            operLogService.save(entity);
        } catch (Exception e) {
            // 审计日志失败不影响主业务, 仅打印
            log.warn("[OperLog] 写入 sys_oper_log 失败: {}", e.getMessage());
        }
    }
}
