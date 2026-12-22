package com.cmpp.business.script.engine.thread;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 脚本线程注册表(阶段18c-1)。
 * <p>开发者: licx 2026-12。忠实对齐老系统 {@code com.ifeng.cmpp.script.manage.ScriptThreadManager}
 * 的单体注册表语义:</p>
 * <ul>
 *   <li>老系统: 单例 {@code ConcurrentHashMap<String, ScriptStates> smap}, {@code startScript} 注册、
 *       {@code interruptScript(key)} 置 {@code Status.Interrupted}、{@code finishScript(key)} 移除、
 *       {@code getSSList()} 列表; key 前缀为 nodeId, Action 层按 nodeId 过滤。</li>
 *   <li>新系统: Spring 单例 Bean, 内部同样以 {@code ConcurrentHashMap<String, ScriptThreadState>} 为核心,
 *       额外提供有界守护线程池异步执行、执行句柄 Future、Rhino Context 主动 interrupt、
 *       结束态保留(供前台轮询)与定时清理。</li>
 * </ul>
 *
 * <p><b>中断语义(协作式优先)</b>: 老系统仅置标志位, 依赖脚本自身检查; 新系统在沙箱指令观察点
 * 与 {@link #isInterrupted(String)} 检查点抛 {@link ScriptThreadInterruptedException}, 同时在脚本
 * 阻塞于插件 Java 调用时调用 {@link Context#interrupt()} 唤醒。若脚本处于不可中断的纯 CPU 死循环,
 * 仍由阶段7 指令计数超时(默认 300 万指令)兜底终止, 不会永久占用线程。</p>
 *
 * <p><b>远程拓扑说明</b>: 老系统 daemon 节点与 web 节点间通过 HTTP 合并/中断跨机脚本线程
 * (ScriptThreadAction.list/interrupt 的 cmpp.daemonize.baseurl 分支), 依赖远程 CmppRT 拓扑,
 * 按阶段18 路线归入 #49; 本注册表只覆盖当前应用节点(单体)内的脚本线程。</p>
 *
 * @author licx
 */
@Component
public class ScriptThreadRegistry {

    private static final Logger log = LoggerFactory.getLogger(ScriptThreadRegistry.class);

    /** 结束态线程在内存中保留时长(毫秒), 供前台列表/详情轮询; 超时由清理任务移除 */
    private static final long FINISHED_RETENTION_MS = 10 * 60 * 1000L;

    /** 线程池核心/最大线程数: 脚本多为短任务, 有界队列 + CallerRuns 兜底, 避免无限创建线程 */
    private static final int CORE_POOL = 4;
    private static final int MAX_POOL = 16;
    private static final int QUEUE_CAPACITY = 200;

    private final ConcurrentHashMap<String, ScriptThreadState> threads = new ConcurrentHashMap<>();

    private final ExecutorService pool;

    public ScriptThreadRegistry() {
        ThreadFactory tf = new ThreadFactory() {
            private final AtomicInteger seq = new AtomicInteger(1);
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "cmpp-script-runner-" + seq.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        };
        this.pool = new ThreadPoolExecutor(
                CORE_POOL, MAX_POOL, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(QUEUE_CAPACITY),
                tf,
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    /**
     * 提交一个脚本线程任务并立即返回运行状态(已注册到注册表)。
     *
     * @param state 已填充基础信息的运行状态(key 必须唯一)
     * @param task  实际执行体(内部应在 finally 调用 {@link #finish} 回填结果)
     * @return 注册后的状态
     */
    public ScriptThreadState submit(ScriptThreadState state, Runnable task) {
        threads.put(state.getKey(), state);
        try {
            state.setFuture(pool.submit(() -> {
                try {
                    task.run();
                } catch (Throwable t) {
                    // 执行体未捕获的兜底: 标记 ERROR, 避免线程状态永远停在 RUNNING
                    log.warn("[阶段18c] 脚本线程 {} 未捕获异常: {}", state.getKey(), t.getMessage());
                    markError(state.getKey(), t.getMessage());
                }
            }));
        } catch (Exception e) {
            threads.remove(state.getKey());
            throw new IllegalStateException("脚本线程提交失败(线程池可能已满): " + e.getMessage(), e);
        }
        log.info("[阶段18c] 注册脚本线程 key={} nodeId={} operator={}",
                state.getKey(), state.getNodeId(), state.getOperatorName());
        return state;
    }

    /** 按 key 获取线程状态(对齐老 get(key)) */
    public ScriptThreadState get(String key) {
        return key == null ? null : threads.get(key);
    }

    /**
     * 列出线程(对齐老 getSSList), 可按节点过滤。
     *
     * @param nodeId 节点雪花 ID; null 表示不过滤(admin 全部视角)
     * @param includeFinished 是否包含已结束但仍在保留期内的线程
     */
    public List<ScriptThreadState> list(Long nodeId, boolean includeFinished) {
        List<ScriptThreadState> list = new ArrayList<>();
        for (ScriptThreadState s : threads.values()) {
            if (!includeFinished && s.getStatus() != ScriptThreadState.Status.RUNNING
                    && s.getStatus() != ScriptThreadState.Status.INTERRUPTED) {
                continue;
            }
            if (nodeId != null && !nodeId.equals(s.getNodeId())) {
                continue;
            }
            list.add(s);
        }
        list.sort(Comparator.comparing(ScriptThreadState::getStartTime,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return list;
    }

    /**
     * 请求中断(对齐老 interruptScript): 置协作式标志 + 唤醒 Rhino Context + cancel 兜底。
     * 幂等: 对不存在/已结束的 key 返回 false, 不抛异常(老系统对 null state 直接忽略)。
     *
     * @param key 线程 key(支持逗号分隔批量, 对齐老 Action skey.split(","))
     * @param by  中断操作人
     * @return 实际命中并发出中断请求的 key 数量
     */
    public int interrupt(String key, String by) {
        if (key == null || key.isBlank()) {
            return 0;
        }
        int hit = 0;
        for (String raw : key.split(",")) {
            String k = raw.trim();
            if (k.isEmpty()) {
                continue;
            }
            ScriptThreadState s = threads.get(k);
            if (s == null) {
                continue;
            }
            if (s.getStatus() == ScriptThreadState.Status.FINISHED
                    || s.getStatus() == ScriptThreadState.Status.KILLED
                    || s.getStatus() == ScriptThreadState.Status.ERROR) {
                continue;
            }
            s.requestInterrupt(by);
            // 1) 协作式: 沙箱指令观察点(每 10000 条指令)与插件检查点读取标志后抛中断异常退出;
            //    脚本阻塞在插件 Java 调用时, 由插件内部检查 ScriptThreadContext/注册表标志响应。
            // 2) 兜底: 取消 Future(若任务尚未开始则直接取消; 对正在运行的线程发 interrupt 信号,
            //    纯 CPU 死循环仍由阶段7 指令计数超时终止)。
            if (s.getFuture() != null) {
                s.getFuture().cancel(true);
            }
            hit++;
            log.info("[阶段18c] 请求中断脚本线程 key={} by={}", k, by);
        }
        return hit;
    }

    /** 沙箱/插件检查点: 该 key 是否被请求中断(对齐老 isInterrupted) */
    public boolean isInterrupted(String key) {
        ScriptThreadState s = key == null ? null : threads.get(key);
        return s != null && s.isInterruptRequested();
    }

    /**
     * 执行正常结束(对齐老 finishScript 的"移除", 但新系统保留结束态一段时间供前台轮询)。
     *
     * @param key          线程 key
     * @param execLogId    落库执行日志 ID
     * @param resultSummary 结果摘要
     * @param stdoutText   控制台输出
     * @param costMs       耗时
     */
    public void finish(String key, Long execLogId, String resultSummary, String stdoutText, long costMs) {
        ScriptThreadState s = threads.get(key);
        if (s == null) {
            return;
        }
        s.setEndTime(LocalDateTime.now());
        s.setCostMs(costMs);
        s.setExecLogId(execLogId);
        s.setResultSummary(abbreviate(resultSummary, 2000));
        s.setStdoutText(abbreviate(stdoutText, 8000));
        if (s.getStatus() == ScriptThreadState.Status.INTERRUPTED || s.isInterruptRequested()) {
            s.setStatus(ScriptThreadState.Status.KILLED);
            s.setErrorMessage("脚本线程被手动中断");
        } else {
            s.setStatus(ScriptThreadState.Status.FINISHED);
        }
    }

    /** 执行异常结束 */
    public void markError(String key, String errorMessage) {
        ScriptThreadState s = threads.get(key);
        if (s == null) {
            return;
        }
        s.setEndTime(LocalDateTime.now());
        s.setErrorMessage(abbreviate(errorMessage, 2000));
        if (s.isInterruptRequested()) {
            s.setStatus(ScriptThreadState.Status.KILLED);
        } else {
            s.setStatus(ScriptThreadState.Status.ERROR);
        }
    }

    /** 清理超过保留期的结束态线程(由定时任务或列表查询触发, 单体内存态, 重启即清空) */
    public int purgeFinished() {
        LocalDateTime cutoff = LocalDateTime.now().minusNanos(TimeUnit.MILLISECONDS.toNanos(FINISHED_RETENTION_MS));
        int removed = 0;
        for (Map.Entry<String, ScriptThreadState> e : threads.entrySet()) {
            ScriptThreadState s = e.getValue();
            boolean terminal = s.getStatus() == ScriptThreadState.Status.FINISHED
                    || s.getStatus() == ScriptThreadState.Status.KILLED
                    || s.getStatus() == ScriptThreadState.Status.ERROR;
            if (terminal && s.getEndTime() != null && s.getEndTime().isBefore(cutoff)) {
                threads.remove(e.getKey());
                removed++;
            }
        }
        return removed;
    }

    /** 当前运行中(含中断请求中)线程数 */
    public int runningCount() {
        int n = 0;
        for (ScriptThreadState s : threads.values()) {
            if (s.getStatus() == ScriptThreadState.Status.RUNNING
                    || s.getStatus() == ScriptThreadState.Status.INTERRUPTED) {
                n++;
            }
        }
        return n;
    }

    private String abbreviate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max) + "...(截断)";
    }

    @PreDestroy
    public void shutdown() {
        pool.shutdownNow();
        try {
            if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("[阶段18c] 脚本线程池关闭超时, 强制结束");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
