package com.cmpp.business.script.engine;

import com.cmpp.business.script.engine.plugin.LogPlugin;
import com.cmpp.business.script.engine.thread.ScriptThreadContext;
import com.cmpp.business.script.engine.thread.ScriptThreadInterruptedException;
import com.cmpp.business.script.engine.thread.ScriptThreadRegistry;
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
    private final ScriptThreadRegistry threadRegistry;

    public ScriptSandboxExecutor(ScriptPluginRegistry registry, ScriptThreadRegistry threadRegistry) {
        this.registry = registry;
        this.threadRegistry = threadRegistry;
    }

    /**
     * 执行脚本(无线程 key, 同步调试/历史调用兼容)。
     *
     * @param code       JS 源码
     * @param params     注入全局变量 params 的入参(可为 null)
     * @param timeoutMs  期望超时毫秒(用于指令上限换算与日志; 实际以指令计数为准)
     * @return 执行结果(返回值文本 + 控制台文本 + 耗时)
     */
    public ExecResult execute(String code, Map<String, Object> params, long timeoutMs) {
        return execute(code, params, timeoutMs, null);
    }

    /**
     * 执行脚本(阶段18c-1: 带线程运行 key, 支持协作式中断)。
     * <p>当 {@code threadKey} 非空时: ① 指令观察点每 10000 条指令检查注册表中断标志,
     * 命中即抛 {@link ScriptThreadInterruptedException}; ② 把当前 Rhino Context 注册到线程状态,
     * 供中断接口在脚本阻塞于插件 Java 调用时 {@code Context.interrupt()} 唤醒;
     * ③ 执行线程绑定 {@link ScriptThreadContext} 供插件读取当前 key。</p>
     *
     * @param code       JS 源码
     * @param params     注入全局变量 params 的入参(可为 null)
     * @param timeoutMs  期望超时毫秒(用于指令上限换算与日志; 实际以指令计数为准)
     * @param threadKey  脚本线程注册表 key(异步线程管理传入; 同步调试传 null)
     * @return 执行结果(返回值文本 + 控制台文本 + 耗时)
     */
    public ExecResult execute(String code, Map<String, Object> params, long timeoutMs, String threadKey) {
        long start = System.currentTimeMillis();
        ScriptConsole console = new ScriptConsole();
        // 指令上限按超时粗略换算: 每毫秒约 2000 条指令, 并设上下限保护
        long maxInstructions = Math.max(500_000L, Math.min(20_000_000L, timeoutMs * 2000L));
        final String key = threadKey;
        // 观察点额外检查协作式中断标志(阶段18c-1): 命中即抛中断异常, 由下方 catch 归类为 KILLED
        SandboxContextFactory factory = new SandboxContextFactory(maxInstructions, () -> {
            if (key != null && threadRegistry.isInterrupted(key)) {
                throw new ScriptThreadInterruptedException("脚本线程被手动中断(key=" + key + ")");
            }
        });
        Context cx = factory.enterContext();
        // 启用指令计数观察: 每 10000 条指令回调 factory.observeInstructionCount, 死循环/超量脚本被终止
        cx.setInstructionObserverThreshold(10_000);
        cx.setClassShutter(factory::visibleToScripts);
        cx.setOptimizationLevel(9);
        cx.setLanguageVersion(Context.VERSION_ES6);
        cx.setGeneratingDebug(false);
        cx.setGeneratingSource(false);

        // 阶段18c-1: 绑定 ThreadLocal key(供插件/执行链读取当前脚本运行标识)
        if (key != null) {
            ScriptThreadContext.setKey(key);
        }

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
        } catch (ScriptThreadInterruptedException e) {
            // 阶段18c-1: 用户手动中断(协作式), 状态标记 KILLED, 区别于超时/脚本失败
            status = "KILLED";
            errorMessage = e.getMessage();
            resultText = "";
            log.warn("[阶段18c] 脚本线程被中断: {}", e.getMessage());
        } catch (ScriptSandboxException e) {
            status = "TIMEOUT".equals(e.getKind()) ? "TIMEOUT" : "FAIL";
            errorMessage = e.getMessage();
            resultText = "";
            log.warn("[阶段7] 脚本沙箱拦截: {}", e.getMessage());
        } catch (Exception e) {
            // Rhino 可能把指令计数异常/中断异常包装为 WrappedException, 解包识别
            ScriptThreadInterruptedException tie = unwrap(e, ScriptThreadInterruptedException.class);
            if (tie != null) {
                status = "KILLED";
                errorMessage = tie.getMessage();
                resultText = "";
                log.warn("[阶段18c] 脚本线程被中断(包装): {}", tie.getMessage());
            } else {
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
            }
        } finally {
            if (logPlugin != null) {
                logPlugin.unbind();
            }
            if (key != null) {
                ScriptThreadContext.clear();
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
        return unwrap(t, ScriptSandboxException.class);
    }

    /** 沿异常因果链查找指定类型异常(Rhino 可能把脚本侧异常包装为 WrappedException) */
    private <T extends Throwable> T unwrap(Throwable t, Class<T> type) {
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 8) {
            if (type.isInstance(cur)) {
                return type.cast(cur);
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
