package com.cmpp.business.workflow.service;

import com.cmpp.business.workflow.entity.WfPluginStatus;
import com.cmpp.common.result.PageResult;
import org.flowable.engine.delegate.DelegateExecution;

import java.util.List;
import java.util.Map;

/**
 * 工作流插件运行时服务 (阶段14d)。
 * <p>
 * 开发者: licx 2026-12。承接旧自研工作流脚本插件(SwitchConditionScriptPlugin /
 * ConditionScriptPlugin / AbstractScriptPlugin)的运行时语义, 在 Flowable 7 上重建:
 * <ul>
 *   <li>脚本条件执行: CONDITION 取布尔(旧 dataPool.flag), SWITCH 取分支字符串(旧 dataPool.__condition__);</li>
 *   <li>插件状态机: 1 运行 / 2 异常 / 3 正常终止 / 4 挂起(对齐旧 PluginStatus);</li>
 *   <li>状态查询: 按实例(旧 PluginStatusMapper.getPluginStatus)、按 nodeId+formId+articleId 反查(旧 queryPluginStatus);</li>
 *   <li>手动试跑: 不依赖流程实例的脚本条件调试。</li>
 * </ul>
 * 注意: 旧插件执行器依赖 cmpp_script 旧脚本上下文与自研引擎, 本服务复用阶段7 Rhino 沙箱,
 * 属"实现层重建、操作语义对齐", 非旧 Action 1:1 平移。
 *
 * @author licx
 */
public interface WfPluginRuntimeService {

    /**
     * Flowable 服务任务脚本条件入口(由 ${wfScriptPluginDelegate.run(...)} 调用)。
     *
     * @param execution  Flowable 执行上下文(流程变量作为 dataPool)
     * @param scriptCode 脚本编码(scr_script_def.script_code); 支持 "inline:源码" 调试前缀
     * @param mode       CONDITION(布尔分支) / SWITCH(字符串分支)
     * @param resultVar  结果写回的流程变量名(CONDITION 默认 flag, SWITCH 默认 __condition__)
     * @return 执行结果摘要(pluginStatusId/status/resultValue/resultVar/costMs)
     */
    Map<String, Object> runScriptCondition(DelegateExecution execution, String scriptCode, String mode, String resultVar);

    /** 按流程实例查插件状态(保真旧 PluginStatusMapper.getPluginStatus) */
    List<WfPluginStatus> listByInstance(String processInstanceId);

    /** 插件状态分页(管理视图) */
    PageResult<WfPluginStatus> page(long pageNum, long pageSize, String processInstanceId,
                                     Long nodeId, Integer status, String pluginCode);

    /**
     * 旧 queryPluginStatus 反查形态: nodeId + formId + articleId(业务键) 先定位流程实例, 再查插件状态。
     * 新系统用 ACT_HI_PROCINST.business_key_ 与 wf_process_ext(node_id/form_id) 承接关联。
     */
    List<WfPluginStatus> resolveByNodeFormArticle(Long nodeId, Long formId, String articleId);

    /** 手动试跑脚本条件(不依赖流程实例, 仍写一条插件状态便于审计) */
    Map<String, Object> testRun(String scriptCode, String mode, Map<String, Object> params);
}
