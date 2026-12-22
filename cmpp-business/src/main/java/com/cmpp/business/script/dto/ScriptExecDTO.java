package com.cmpp.business.script.dto;

import lombok.Data;

/**
 * 脚本调试/运行入参(阶段7)。
 * <p>scriptId 非空时执行已保存脚本(取其当前版本源码); 否则执行 code 临时脚本(不落定义, 仅落执行日志)。</p>
 *
 * @author licx
 */
@Data
public class ScriptExecDTO {

    /** 已保存脚本ID(优先) */
    private Long scriptId;

    /** 临时脚本源码(scriptId 为空时使用) */
    private String code;

    /** 入参 JSON 字符串, 注入全局 params/dataPool */
    private String paramsJson;

    /** 超时毫秒, 默认 5000, 上限 30000 */
    private Long timeoutMs;

    /** DEBUG 调试 / RUN 正式运行, 默认 DEBUG */
    private String triggerType;

    /** 所属节点雪花ID(阶段18b 运行时上下文传入); 为空则日志不绑定节点, admin 可见 */
    private Long nodeId;
}
