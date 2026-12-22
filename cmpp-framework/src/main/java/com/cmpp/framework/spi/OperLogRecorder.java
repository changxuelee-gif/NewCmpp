package com.cmpp.framework.spi;

/**
 * 操作日志落库 SPI
 * <p>
 * 开发者: licx 2026-12 全新重构
 * framework 不反向依赖 system 模块, 故定义该接口; 由 cmpp-system 提供实现写入 sys_oper_log。
 * 切面通过 ObjectProvider 可选获取, 即使无实现也不影响主业务。
 * </p>
 */
public interface OperLogRecorder {

    /**
     * 保存一条操作日志(实现方需自行 try-catch, 不得抛出影响业务)
     */
    void record(OperLogRecord record);
}
