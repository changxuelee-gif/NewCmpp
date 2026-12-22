package com.cmpp.business.script.engine.thread;

/**
 * 脚本线程协作式中断异常(阶段18c-1)。
 * <p>开发者: licx 2026-12。当脚本执行线程在沙箱指令观察点或插件检查点发现
 * {@link ScriptThreadRegistry#isInterrupted(String)} 为 true 时抛出, 由执行器捕获并把线程状态置为 KILLED。
 * 与阶段7 的指令计数超时 {@code ScriptSandboxException(TIMEOUT)} 区分: 本异常表示"用户手动停止"。</p>
 *
 * @author licx
 */
public class ScriptThreadInterruptedException extends RuntimeException {

    public ScriptThreadInterruptedException(String message) {
        super(message);
    }
}
