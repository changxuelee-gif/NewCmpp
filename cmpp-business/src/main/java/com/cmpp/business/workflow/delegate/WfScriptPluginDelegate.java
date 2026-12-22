package com.cmpp.business.workflow.delegate;

import com.cmpp.business.workflow.service.WfPluginRuntimeService;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.delegate.DelegateExecution;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 工作流脚本条件插件委托 (阶段14d)。
 * <p>
 * 开发者: licx 2026-12。对齐旧 SwitchConditionScriptPlugin / ConditionScriptPlugin 的
 * "脚本执行 -> 返回条件 -> 引擎选分支" 语义, 在 Flowable 7 上以无状态 Spring Bean 承接。
 * <p>
 * BPMN 服务任务推荐用 expression 方式调用(无字段状态、线程安全):
 * <pre>
 * &lt;serviceTask id="scriptCond" name="脚本条件"
 *     flowable:expression="${wfScriptPluginDelegate.run(execution,'wf.smoke.cond','CONDITION','flag')}"/&gt;
 * </pre>
 * 其中:
 * <ul>
 *   <li>scriptCode: scr_script_def.script_code, 或 "inline:JS源码" 调试前缀;</li>
 *   <li>mode: CONDITION(返回布尔, 写回 flag) / SWITCH(返回分支 key, 写回 __condition__);</li>
 *   <li>resultVar: 写回流程变量名, 供后续排他网关 UEL 条件(如 ${flag==true} / ${__condition__=='vip'})使用。</li>
 * </ul>
 * 旧系统的插件配置(ids/scriptType/suspendsOnException/exceptionids/mailTo 等)在新系统映射为:
 * 脚本编码 + 模式 + 结果变量 + 状态审计(wf_plugin_status); 异常脚本/邮件短信报警随阶段14d+ 插件节点补全。
 *
 * @author licx
 */
@Component("wfScriptPluginDelegate")
@RequiredArgsConstructor
public class WfScriptPluginDelegate {

    private final WfPluginRuntimeService pluginRuntimeService;

    /**
     * 服务任务入口。
     *
     * @param execution  Flowable 执行上下文(表达式内置变量 execution)
     * @param scriptCode 脚本编码或 inline: 源码
     * @param mode       CONDITION / SWITCH
     * @param resultVar  结果写回变量名(可空, 用默认 flag / __condition__)
     * @return 执行结果摘要
     */
    public Map<String, Object> run(DelegateExecution execution, String scriptCode, String mode, String resultVar) {
        return pluginRuntimeService.runScriptCondition(execution, scriptCode, mode, resultVar);
    }
}
