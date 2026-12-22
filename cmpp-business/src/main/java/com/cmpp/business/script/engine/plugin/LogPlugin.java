package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptConsole;
import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

/**
 * 日志插件(阶段7)。JS 中以 {@code log.info('...')} 调用, 输出进入执行日志 stdout。
 * 对应旧 cmpp_script 的 LogPlugin。
 *
 * @author licx
 */
@Component
public class LogPlugin implements ScriptPlugin {

    /** 每次执行由执行器注入独立控制台, 避免多线程串扰 */
    private final ThreadLocal<ScriptConsole> consoleHolder = new ThreadLocal<>();

    public void bind(ScriptConsole console) {
        consoleHolder.set(console);
    }

    public void unbind() {
        consoleHolder.remove();
    }

    private ScriptConsole console() {
        ScriptConsole c = consoleHolder.get();
        return c != null ? c : new ScriptConsole();
    }

    public void debug(Object... args) {
        console().log(args);
    }

    public void info(Object... args) {
        console().info(args);
    }

    public void warn(Object... args) {
        console().warn(args);
    }

    public void error(Object... args) {
        console().error(args);
    }

    @Override
    public String code() {
        return "log";
    }

    @Override
    public String name() {
        return "日志插件";
    }

    @Override
    public String category() {
        return "日志";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "脚本内日志输出, 支持 debug/info/warn/error, 输出随执行日志保存。";
    }
}
