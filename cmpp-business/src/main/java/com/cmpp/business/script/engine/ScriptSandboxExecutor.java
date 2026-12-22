package com.cmpp.business.script.engine;

import com.cmpp.business.script.engine.plugin.LogPlugin;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本沙箱执行器(阶段7)。
 * <p>开发者: licx 2026-12。基于 Rhino, 每次执行:
 * <ol>
 *   <li>新建 {@link SandboxContextFactory}(指令计数上限) 并 enterContext;</li>
 *   <li>设置 ClassShutter 类白名单、优化级别、版本;</li>
 *   <li>initStandardObjects 后注入 console/out、params、各内置插件实例;</li>
 *   <li>evaluateString 执行, 捕获返回值与控制台输出;</li>
 *   <li>finally Context.exit(), 不残留线程上下文。</li>
 * </ol>
 * 超时由指令计数触发 {@link ScriptSandboxException}(TIMEOUT); 危险类访问由 ClassShutter 拒绝。</p>
 *
 * @author licx
 */
@Component
public class ScriptSandboxExecutor {

    private static final Logger log = LoggerFactory.getLogger(ScriptSandboxExecutor.class);

    /** 默认指令上限(约对应毫秒级~秒级, 视脚本复杂度; 死循环会被快速终止) */
    private static final long DEFAULT_MAX_INSTRUCTIONS = 3_000_000L;

    private final ScriptPluginRegistry registry;

    public ScriptSandboxExecutor(ScriptPluginRegistry registry) {
        this.registry = registry;
    }

    /**
     * 执行脚本。
     *
     * @param code       JS 源码
     * @param params     注入全局变量 params 的入参(可为 null)
     * @param timeoutMs  期望超时毫秒(用于指令上限换算与日志; 实际以指令计数为准)
     * @return 执行结果(返回值文本 + 控制台文本 + 耗时)
     */
    public ExecResult execute(String code, Map<String, Object> params, long timeoutMs) {
        long start = System.currentTimeMillis();
        ScriptConsole console = new ScriptConsole();
        // 指令上限按超时粗略换算: 每毫秒约 2000 条指令, 并设上下限保护
        long maxInstructions = Math.max(500_000L, Math.min(20_000_000L, timeoutMs * 2000L));
        SandboxContextFactory factory = new SandboxContextFactory(maxInstructions);
        Context cx = factory.enterContext();
        // 启用指令计数观察: 每 10000 条指令回调 factory.observeInstructionCount, 死循环/超量脚本被终止
        cx.setInstructionObserverThreshold(10_000);
        cx.setClassShutter(factory::visibleToScripts);
        cx.setOptimizationLevel(9);
        cx.setLanguageVersion(Context.VERSION_ES6);
        cx.setGeneratingDebug(false);
        cx.setGeneratingSource(false);

        // 绑定 log 插件到本次控制台
        LogPlugin logPlugin = (LogPlugin) registry.get("log");
        if (logPlugin != null) {
            logPlugin.bind(console);
        }

        String resultText;
        String status = "SUCCESS";
        String errorMessage = null;
        try {
            Scriptable scope = cx.initStandardObjects();

            // 最小权限(纵深防御第二层): 移除 Rhino 注入的顶层 Java 包别名(Packages/java/javax 等),
            // 脚本无法主动触碰 JDK 类; 业务能力一律通过下方显式注入的内置插件暴露。
            // ClassShutter 作为硬边界兜底(拦截注入对象方法链可能触及的类)。
            for (String alias : new String[]{"Packages", "java", "javax", "org", "com", "sun"}) {
                ScriptableObject.deleteProperty(scope, alias);
            }

            // 源码级危险调用预检(第一层, 友好中文报错); 命中即按安全拦截处理, 不进入引擎执行
            String danger = SandboxContextFactory.detectDangerousSource(code);
            if (danger != null) {
                throw new ScriptSandboxException("SECURITY", danger);
            }

            // 控制台: console 与旧脚本兼容的 out
            ScriptableObject.putProperty(scope, "console", Context.javaToJS(console, scope));
            ScriptableObject.putProperty(scope, "out", Context.javaToJS(console, scope));

            // 入参: 递归转为 JS 原生对象/数组, 保证脚本中 params.name 直接属性访问(Java Map 包装不会自动按 key 取属性)
            Map<String, Object> safeParams = params == null ? new LinkedHashMap<>() : params;
            Object paramsJs = toJsObject(safeParams, cx, scope);
            ScriptableObject.putProperty(scope, "params", paramsJs);
            // 兼容旧脚本 dataPool 命名
            ScriptableObject.putProperty(scope, "dataPool", paramsJs);

            // 注入全部内置插件为全局变量(JS 中 log.info / string.trim ...)
            for (ScriptPlugin plugin : registry.all()) {
                ScriptableObject.putProperty(scope, plugin.code(), Context.javaToJS(plugin, scope));
            }

            Object result = cx.evaluateString(scope, code, "cmpp-script", 1, null);
            resultText = result == null || Context.getUndefinedValue().equals(result)
                    ? "" : Context.toString(result);
        } catch (ScriptSandboxException e) {
            status = "TIMEOUT".equals(e.getKind()) ? "TIMEOUT" : "FAIL";
            errorMessage = e.getMessage();
            resultText = "";
            log.warn("[阶段7] 脚本沙箱拦截: {}", e.getMessage());
        } catch (Exception e) {
            // Rhino 可能把指令计数异常包装为 WrappedException, 解包识别超时/安全拦截
            ScriptSandboxException sse = unwrapSandbox(e);
            if (sse != null) {
                status = "TIMEOUT".equals(sse.getKind()) ? "TIMEOUT" : "FAIL";
                errorMessage = sse.getMessage();
                log.warn("[阶段7] 脚本沙箱拦截(包装): {}", sse.getMessage());
            } else {
                status = "FAIL";
                errorMessage = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                log.warn("[阶段7] 脚本执行异常: {}", errorMessage);
            }
            resultText = "";
        } finally {
            if (logPlugin != null) {
                logPlugin.unbind();
            }
            Context.exit();
        }

        long cost = System.currentTimeMillis() - start;
        ExecResult r = new ExecResult();
        r.status = status;
        r.resultText = resultText;
        r.stdoutText = console.toText();
        r.errorMessage = errorMessage;
        r.costMs = cost;
        return r;
    }

    /** 把 Java Map/List 递归转换为 Rhino 原生 JS 对象/数组, 其余类型走 javaToJS */
    private Object toJsObject(Object value, Context cx, Scriptable scope) {
        if (value instanceof Map<?, ?> map) {
            Scriptable obj = cx.newObject(scope);
            for (Map.Entry<?, ?> e : map.entrySet()) {
                ScriptableObject.putProperty(obj, String.valueOf(e.getKey()),
                        toJsObject(e.getValue(), cx, scope));
            }
            return obj;
        }
        if (value instanceof List<?> list) {
            Scriptable arr = cx.newArray(scope, list.size());
            for (int i = 0; i < list.size(); i++) {
                ScriptableObject.putProperty(arr, i, toJsObject(list.get(i), cx, scope));
            }
            return arr;
        }
        return Context.javaToJS(value, scope);
    }

    /** 沿异常因果链查找 ScriptSandboxException(Rhino 可能包装) */
    private ScriptSandboxException unwrapSandbox(Throwable t) {
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 8) {
            if (cur instanceof ScriptSandboxException sse) {
                return sse;
            }
            cur = cur.getCause();
            depth++;
        }
        return null;
    }

    /** 执行结果 */
    public static class ExecResult {
        public String status;
        public String resultText;
        public String stdoutText;
        public String errorMessage;
        public long costMs;
    }
}
