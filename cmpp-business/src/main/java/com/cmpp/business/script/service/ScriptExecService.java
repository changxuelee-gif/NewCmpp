package com.cmpp.business.script.service;

import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.common.result.PageResult;

/**
 * 脚本调试/运行服务(阶段7)。
 *
 * @author licx
 */
public interface ScriptExecService {

    /** 执行脚本并落执行日志, 返回含结果/stdout/耗时/状态的日志实体 */
    ScriptExecLog execute(ScriptExecDTO dto, Long operatorId, String operatorName);

    PageResult<ScriptExecLog> logs(long pageNum, long pageSize, Long scriptId, String status);

    /** 解析操作人显示名(查 sys_user, 失败回退登录ID) */
    String resolveOperatorName(Long operatorId);
}
