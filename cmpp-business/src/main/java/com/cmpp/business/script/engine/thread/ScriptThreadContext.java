package com.cmpp.business.script.engine.thread;

/**
 * 脚本线程运行上下文(阶段18c-1)。
 * <p>开发者: licx 2026-12。对齐老系统 {@code com.ifeng.cmpp.script.ScriptThreadLocal}:
 * 老系统用 ThreadLocal 保存当前脚本运行 key(script_run_key)、流程实例 ID、脚本输出缓冲等,
 * 供插件/执行链在同一执行线程内读取当前运行标识。新系统仅保留线程 key 与中断标志的透传,
 * 输出仍由 {@code ScriptConsole} 收集、执行日志落库; 流程实例 ID 等随工作流插件在后续批次扩展。</p>
 *
 * <p>异步线程池复用线程, 必须在任务结束时 {@link #clear()}, 避免 key 串到下一个脚本任务。</p>
 *
 * @author licx
 */
public final class ScriptThreadContext {

    private static final ThreadLocal<String> CURRENT_KEY = new ThreadLocal<>();

    private ScriptThreadContext() {
    }

    /** 绑定当前执行线程的脚本运行 key */
    public static void setKey(String key) {
        CURRENT_KEY.set(key);
    }

    /** 获取当前执行线程的脚本运行 key(非脚本线程返回 null) */
    public static String getKey() {
        return CURRENT_KEY.get();
    }

    /** 清理线程上下文(任务 finally 调用) */
    public static void clear() {
        CURRENT_KEY.remove();
    }
}
