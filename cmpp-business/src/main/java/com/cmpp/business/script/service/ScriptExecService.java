package com.cmpp.business.script.service;

import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.engine.thread.ScriptThreadState;
import com.cmpp.common.result.PageResult;

import java.util.List;

/**
 * 脚本调试/运行服务(阶段7; 阶段18c-1 增加异步线程管理)。
 *
 * @author licx
 */
public interface ScriptExecService {

    /** 执行脚本并落执行日志, 返回含结果/stdout/耗时/状态的日志实体 */
    ScriptExecLog execute(ScriptExecDTO dto, Long operatorId, String operatorName);

    PageResult<ScriptExecLog> logs(long pageNum, long pageSize, Long scriptId, String status);

    /** 解析操作人显示名(查 sys_user, 失败回退登录ID) */
    String resolveOperatorName(Long operatorId);

    /**
     * 阶段18c-1: 异步提交脚本执行到脚本线程池, 立即返回线程状态(含 key)。
     * 执行结束后回填线程状态并落 scr_script_exec_log, 前台可凭 key 轮询/中断。
     *
     * @param dto          执行入参(与同步 execute 一致)
     * @param operatorId   操作人 ID
     * @param operatorName 操作人显示名
     * @return 已注册的运行线程状态
     */
    ScriptThreadState submitAsync(ScriptExecDTO dto, Long operatorId, String operatorName);

    /**
     * 阶段18c-1: 列出当前节点(或全部)脚本线程。
     *
     * @param nodeId          节点雪花 ID; null=全部(admin)
     * @param includeFinished 是否包含结束保留期内的线程
     */
    List<ScriptThreadState> listThreads(Long nodeId, boolean includeFinished);

    /** 阶段18c-1: 按 key 查询线程详情(不存在返回 null) */
    ScriptThreadState getThread(String key);

    /**
     * 阶段18c-1: 请求中断脚本线程(支持逗号分隔批量)。
     *
     * @return 实际命中并发出中断请求的线程数
     */
    int interruptThreads(String keys, String operatorName);
}
