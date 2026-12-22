package com.cmpp.business.script.engine.thread;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 脚本运行线程状态(阶段18c-1)。
 * <p>开发者: licx 2026-12。忠实对齐老系统 {@code com.ifeng.cmpp.script.manage.ScriptStates}:
 * 老系统以 {@code ConcurrentHashMap<String, ScriptStates>} 保存正在运行的脚本线程,
 * key 形如 {@code nodeId_scriptMd5_startTime_random}, 状态机仅 Running / Interrupted,
 * 中断采用<b>协作式</b> {@code setStatus(Interrupted)}(由脚本执行循环/指令计数观察点响应)。</p>
 *
 * <p>新系统在实现层增强: 除协作式中断标志外, 额外持有运行中的 Rhino {@link org.mozilla.javascript.Context}
 * 引用, 可在脚本阻塞于 Java 插件调用(如 HTTP/DB)时调用 {@code Context.interrupt()} 主动唤醒;
 * 并记录异步执行的 Future、执行日志 ID、结束时间与最终状态, 供前台线程管理页轮询/详情展示。
 * 老系统的 daemon 后台节点跨机 HTTP 合并/中断(scriptThreadMgr!listSerializeOutput/interrupt)
 * 依赖远程拓扑, 按阶段18 路线归入 #49, 本类仅覆盖单体节点内注册表。</p>
 *
 * @author licx
 */
@Data
public class ScriptThreadState {

    /** 运行状态: 对齐老 ScriptStates.Status */
    public enum Status {
        /** 运行中 */
        RUNNING,
        /** 已收到中断请求(协作式, 等待执行循环退出) */
        INTERRUPTED,
        /** 已正常结束(执行完成, 含成功/脚本失败) */
        FINISHED,
        /** 被中断终止 */
        KILLED,
        /** 执行异常结束 */
        ERROR
    }

    /** 线程运行 key(注册表主键, 对齐老 key: nodeId_md5_start_random) */
    private String key;

    /** 所属节点雪花 ID(新系统口径; 老系统为 Integer 节点编码, 仅用于 key 前缀与过滤) */
    private Long nodeId;

    /** 脚本定义 ID(临时脚本为空) */
    private Long scriptId;

    /** 脚本编码(冗余展示) */
    private String scriptCode;

    /** 脚本名称(冗余展示) */
    private String scriptName;

    /** 触发类型 DEBUG / RUN */
    private String triggerType;

    /** 操作人 ID */
    private Long operatorId;

    /** 操作人显示名(对齐老 excutor) */
    private String operatorName;

    /** 超时毫秒(对齐老 timeout) */
    private Long timeoutMs;

    /** 脚本源码(列表/详情展示用; 老系统直接存 script 字段) */
    private String scriptContent;

    /** 入参 JSON(对齐老 dataPool, 仅展示, 不回传前端大字段时由详情接口裁剪) */
    private String paramsJson;

    /** 启动时间(对齐老 startDate) */
    private LocalDateTime startTime;

    /** 结束时间(运行中为空) */
    private LocalDateTime endTime;

    /** 耗时毫秒(结束后回填) */
    private Long costMs;

    /** 当前状态 */
    private volatile Status status = Status.RUNNING;

    /** 中断请求时间(便于审计"何时点的停止") */
    private LocalDateTime interruptTime;

    /** 中断请求人 */
    private String interruptBy;

    /** 执行结束后落库的执行日志 ID(scr_script_exec_log.id), 供详情跳转 */
    private Long execLogId;

    /** 执行结果摘要(返回值/错误信息, 结束后回填, 列表页直接展示) */
    private String resultSummary;

    /** 控制台输出(结束后回填, 详情展示) */
    private String stdoutText;

    /** 错误信息(结束后回填) */
    private String errorMessage;

    /** 异步执行句柄(注册表提交任务后回填, 中断时可 cancel 兜底) */
    private volatile java.util.concurrent.Future<?> future;

    /** 协作式中断标志(与 status=INTERRUPTED 等价, 供沙箱观察点快速读取) */
    private volatile boolean interruptRequested;

    /** 老系统 daemonFlag: 0=前台节点运行, 1=后台 daemon 节点运行; 单体固定 0, 远程合并归 #49 */
    private int daemonFlag = 0;

    /**
     * 标记中断请求(协作式)。
     *
     * @param by 中断操作人
     */
    public void requestInterrupt(String by) {
        this.interruptRequested = true;
        this.interruptTime = LocalDateTime.now();
        this.interruptBy = by;
        if (this.status == Status.RUNNING) {
            this.status = Status.INTERRUPTED;
        }
    }

    /** 是否已经请求中断(沙箱指令观察点/插件循环据此抛出中断异常) */
    public boolean isInterruptRequested() {
        return interruptRequested;
    }
}
