package com.cmpp.business.script.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 脚本控制台输出收集器(阶段7)。
 * <p>注入到 JS 全局变量 {@code console} 与 {@code out}, 脚本调用 console.log(...) / out.println(...)
 * 时写入内存缓冲, 执行结束后随执行日志落库, 不直接写服务端 System.out。</p>
 *
 * @author licx
 */
public class ScriptConsole {

    private final List<String> lines = new ArrayList<>();

    public void log(Object... args) {
        append("LOG", args);
    }

    public void info(Object... args) {
        append("INFO", args);
    }

    public void warn(Object... args) {
        append("WARN", args);
    }

    public void error(Object... args) {
        append("ERROR", args);
    }

    /** 兼容旧脚本 out.println(...) */
    public void println(Object arg) {
        lines.add(String.valueOf(arg));
    }

    public void print(Object arg) {
        lines.add(String.valueOf(arg));
    }

    private void append(String level, Object... args) {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(level).append("] ");
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                if (i > 0) {
                    sb.append(' ');
                }
                sb.append(args[i] == null ? "null" : String.valueOf(args[i]));
            }
        }
        lines.add(sb.toString());
    }

    public String toText() {
        return String.join("\n", lines);
    }

    public List<String> getLines() {
        return lines;
    }
}
