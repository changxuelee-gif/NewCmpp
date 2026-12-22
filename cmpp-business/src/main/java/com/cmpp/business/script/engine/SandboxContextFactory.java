package com.cmpp.business.script.engine;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;

import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Rhino 沙箱 ContextFactory(阶段7)。
 * <p>开发者: licx 2026-12 全新重构。旧 cmpp_script 的 CmppBaseShutter.visibleToScripts 直接 return true(无防护),
 * 本类在其基础上真正加固:</p>
 * <ol>
 *   <li><b>类白名单</b>: 仅放行 java.lang/java.util/java.math/java.text/java.time 等纯计算包,
 *       拒绝 Runtime/ProcessBuilder/System/IO/NIO/Net/Reflect/Script 引擎等危险类, 阻断逃逸;</li>
 *   <li><b>指令计数超时</b>: observeInstructionCount 每 N 条指令检查一次, 超过指令上限抛
 *       {@link ScriptSandboxException}(TIMEOUT), 比线程 interrupt 更可靠(Rhino 指令循环内可触发);</li>
 *   <li>每次执行独立 Context, 不共享 Scope/类加载器。</li>
 * </ol>
 *
 * @author licx
 */
public class SandboxContextFactory extends ContextFactory {

    /** 精确放行的受信平台类(执行器主动注入 Rhino Scope 的控制台/插件接口) */
    private static final Set<String> ALLOWED_CLASSES = Set.of(
            "com.cmpp.business.script.engine.ScriptConsole",
            "com.cmpp.business.script.engine.ScriptPlugin"
    );

    /** 允许脚本访问的 Java 包前缀(白名单) */
    private static final Set<String> ALLOWED_PREFIXES = Set.of(
            "java.lang.",
            "java.util.",
            "java.math.",
            "java.text.",
            "java.time.",
            "java.time.chrono.",
            "java.time.format.",
            "java.time.temporal.",
            "java.time.zone.",
            // 平台内置插件实现类(执行器主动注入, 仅暴露业务方法; 不放行 engine 根包以防触及执行器/注册中心)
            "com.cmpp.business.script.engine.plugin."
    );

    /** 显式拒绝的危险类(即使在 java.lang 下) */
    private static final Set<String> DENIED_CLASSES = Set.of(
            "java.lang.System",
            "java.lang.Runtime",
            "java.lang.ProcessBuilder",
            "java.lang.Thread",
            "java.lang.ClassLoader",
            "java.lang.Class",
            "java.lang.reflect.",
            "java.io.",
            "java.nio.",
            "java.net.",
            "java.nio.file.",
            "javax.script.",
            "org.mozilla.javascript.",
            "java.beans.",
            "java.lang.management."
    );

    private final long maxInstructions;
    private final AtomicLong instructionCount = new AtomicLong(0);

    /** 阶段18c-1: 协作式中断检查回调(指令观察点每 N 条指令调用一次); 为空表示不检查 */
    private final Runnable interruptChecker;

    public SandboxContextFactory(long maxInstructions) {
        this(maxInstructions, null);
    }

    public SandboxContextFactory(long maxInstructions, Runnable interruptChecker) {
        this.maxInstructions = maxInstructions <= 0 ? 2_000_000L : maxInstructions;
        this.interruptChecker = interruptChecker;
    }

    @Override
    protected boolean hasFeature(Context cx, int featureIndex) {
        // 禁用动态 Java 类加载相关特性, 收紧 LiveConnect
        if (featureIndex == Context.FEATURE_ENABLE_JAVA_MAP_ACCESS) {
            return false;
        }
        return super.hasFeature(cx, featureIndex);
    }

    // 说明: Rhino 1.7.15 的指令观察阈值设在 Context 上(执行器 enterContext 后调用
    // cx.setInstructionObserverThreshold(10000)); 达到阈值后回调本类 observeInstructionCount。

    @Override
    protected void observeInstructionCount(Context cx, int instructionCount) {
        long total = this.instructionCount.addAndGet(instructionCount);
        if (total > maxInstructions) {
            throw new ScriptSandboxException("TIMEOUT",
                    "脚本执行超过指令上限(" + maxInstructions + "), 已被沙箱终止(可能存在死循环)");
        }
        // 阶段18c-1: 协作式中断检查(用户在脚本线程管理页点"停止"); 回调内抛 ScriptThreadInterruptedException
        if (interruptChecker != null) {
            interruptChecker.run();
        }
    }

    /**
     * 类访问过滤器: 供 Rhino ClassShutter 回调。返回 true 允许可见。
     */
    public boolean visibleToScripts(String fullClassName) {
        if (fullClassName == null) {
            return false;
        }
        for (String denied : DENIED_CLASSES) {
            if (denied.endsWith(".")) {
                if (fullClassName.startsWith(denied)) {
                    return false;
                }
            } else if (fullClassName.equals(denied)) {
                return false;
            }
        }
        if (ALLOWED_CLASSES.contains(fullClassName)) {
            return true;
        }
        for (String allowed : ALLOWED_PREFIXES) {
            if (fullClassName.startsWith(allowed)) {
                return true;
            }
        }
        // 其余一律拒绝(默认拒绝策略)
        return false;
    }

    /**
     * 源码级危险调用预检(纵深防御第一层, 友好报错)。
     * <p>ClassShutter 对被拒类在 Rhino 解析层会回退为 JavaPackage(不抛明确异常),
     * 这里在执行前用保守正则识别明确的 Java 原生访问/反射/进程/IO/系统调用形态,
     * 命中即给出中文拦截提示; 即使正则被混淆绕过, 仍有删除顶层包别名 + ClassShutter 硬边界兜底。</p>
     *
     * @param code 脚本源码
     * @return 命中的危险片段描述; 未命中返回 null
     */
    public static String detectDangerousSource(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        java.util.regex.Matcher m = DANGEROUS_SOURCE.matcher(code);
        if (m.find()) {
            String hit = m.group().trim();
            return "脚本源码命中沙箱禁止的 Java 原生访问/反射/进程/IO/系统调用(" + hit
                    + ")。脚本运行在受限沙箱中, 请改用内置插件(log/string/util/json/date/db),"
                    + " 或联系平台管理员在白名单中显式开放对应能力。";
        }
        return null;
    }

    /** 保守匹配明确的危险代码形态(业务脚本经内置插件访问能力, 正常不会出现这些 token) */
    private static final java.util.regex.Pattern DANGEROUS_SOURCE = java.util.regex.Pattern.compile(
            "(?i)\\bPackages\\s*\\.|"
                    + "\\bnew\\s+(?:java|javax|com|org|sun)\\b|"
                    + "\\bjava\\.(?:lang\\.(?:Runtime|ProcessBuilder|System|Thread|ClassLoader|Class|reflect)|io|nio|net|reflect|util\\.concurrent)|"
                    + "\\bjavax\\.(?:script|net|io|management)|"
                    + "\\b(?:Runtime|ProcessBuilder)\\s*\\.getRuntime|"
                    + "\\bClass\\s*\\.\\s*forName|"
                    + "\\bSystem\\s*\\.\\s*(?:exit|getProperty|getenv|loadLibrary?|setOut|setErr)");
}
