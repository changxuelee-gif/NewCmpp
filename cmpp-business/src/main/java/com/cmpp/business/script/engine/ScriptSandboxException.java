package com.cmpp.business.script.engine;

/**
 * 脚本沙箱异常(阶段7)。区分超时/安全拦截/普通脚本错误, 便于执行日志分类。
 *
 * @author licx
 */
public class ScriptSandboxException extends RuntimeException {

    /** TIMEOUT 超时 / SECURITY 安全拦截 / ERROR 脚本错误 */
    private final String kind;

    public ScriptSandboxException(String kind, String message) {
        super(message);
        this.kind = kind;
    }

    public String getKind() {
        return kind;
    }
}
