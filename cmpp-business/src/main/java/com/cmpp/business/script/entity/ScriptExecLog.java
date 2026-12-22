package com.cmpp.business.script.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 脚本执行日志实体(阶段7)。对应 scr_script_exec_log。
 * 调试(DEBUG)与正式运行(RUN)均落库, 便于审计与问题回溯。
 *
 * @author licx
 */
@Data
@TableName("scr_script_exec_log")
public class ScriptExecLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long scriptId;

    private String scriptCode;

    /** 所属节点雪花ID(阶段18b); 历史调试日志可能为空, admin 可见全部 */
    private Long nodeId;

    private Integer versionNo;

    /** DEBUG / RUN */
    private String triggerType;

    private Long operatorId;

    private String operatorName;

    /** 入参 JSON */
    private String paramsJson;

    /** 返回值文本 */
    private String resultText;

    /** console/out 输出收集 */
    private String stdoutText;

    /** SUCCESS / FAIL / TIMEOUT */
    private String status;

    private String errorMessage;

    /** 耗时毫秒 */
    private Long costMs;

    private LocalDateTime createTime;
}
