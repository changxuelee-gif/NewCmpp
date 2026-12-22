package com.cmpp.business.workflow.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.script.engine.ScriptSandboxExecutor;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.mapper.ScriptDefMapper;
import com.cmpp.business.workflow.entity.WfPluginStatus;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.mapper.WfPluginStatusMapper;
import com.cmpp.business.workflow.mapper.WfProcessExtMapper;
import com.cmpp.business.workflow.service.WfPluginRuntimeService;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流插件运行时服务实现 (阶段14d)。
 * <p>
 * 开发者: licx 2026-12。在 Flowable 7 + 阶段7 Rhino 沙箱上重建旧自研工作流脚本插件语义:
 * <ul>
 *   <li>CONDITION 模式: 脚本返回布尔(兼容旧 dataPool.flag 副作用), 写回流程变量供排他网关判断;</li>
 *   <li>SWITCH 模式: 脚本返回分支 key 字符串(兼容旧 dataPool.__condition__), 写回流程变量供网关选择;</li>
 *   <li>插件状态机 1运行/2异常/3正常终止/4挂起, 对齐旧 PluginStatus;</li>
 *   <li>状态审计用 REQUIRES_NEW 独立事务落库, 避免服务任务异常导致主流程事务回滚时审计丢失;</li>
 *   <li>查询对齐旧 PluginStatusMapper.getPluginStatus 与 WorkflowStatusService.queryWorkflowInstanceStatus。</li>
 * </ul>
 *
 * @author licx
 */
@Slf4j
@Service
public class WfPluginRuntimeServiceImpl implements WfPluginRuntimeService {

    /** 状态码对齐旧 com.ifeng.cmpp.workflow.model.PluginStatus */
    private static final int STATUS_RUNNING = 1;
    private static final int STATUS_ERROR = 2;
    private static final int STATUS_NORMAL = 3;
    private static final int STATUS_SUSPENDED = 4;

    private static final long SCRIPT_TIMEOUT_MS = 5000L;
    private static final int ERROR_MSG_MAX = 2000;
    private static final int RESULT_MAX = 1024;

    private final WfPluginStatusMapper pluginStatusMapper;
    private final WfProcessExtMapper processExtMapper;
    private final ScriptDefMapper scriptDefMapper;
    private final ScriptSandboxExecutor sandboxExecutor;
    private final RuntimeService runtimeService;
    private final JdbcTemplate jdbcTemplate;
    /** 阶段14e: 节点(类租户)数据隔离助手 */
    private final DataScopeHelper dataScopeHelper;
    /** 状态审计独立事务模板(REQUIRES_NEW), 保证引擎异常回滚不影响插件状态留痕 */
    private final TransactionTemplate txTemplate;

    public WfPluginRuntimeServiceImpl(WfPluginStatusMapper pluginStatusMapper,
                                      WfProcessExtMapper processExtMapper,
                                      ScriptDefMapper scriptDefMapper,
                                      ScriptSandboxExecutor sandboxExecutor,
                                      RuntimeService runtimeService,
                                      JdbcTemplate jdbcTemplate,
                                      DataScopeHelper dataScopeHelper,
                                      PlatformTransactionManager txManager) {
        this.pluginStatusMapper = pluginStatusMapper;
        this.processExtMapper = processExtMapper;
        this.scriptDefMapper = scriptDefMapper;
        this.sandboxExecutor = sandboxExecutor;
        this.runtimeService = runtimeService;
        this.jdbcTemplate = jdbcTemplate;
        this.dataScopeHelper = dataScopeHelper;
        this.txTemplate = new TransactionTemplate(txManager);
        this.txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Map<String, Object> runScriptCondition(DelegateExecution execution, String scriptCode,
                                                  String modeRaw, String resultVarRaw) {
        String mode = normalizeMode(modeRaw);
        String resultVar = hasText(resultVarRaw) ? resultVarRaw.trim()
                : ("SWITCH".equals(mode) ? "__condition__" : "flag");

        // 组装执行上下文(实例/定义/业务键/活动/节点)
        String processInstanceId = execution.getProcessInstanceId();
        String processDefId = execution.getProcessDefinitionId();
        String businessKey = null;
        try {
            ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                    .processInstanceId(processInstanceId).singleResult();
            if (pi != null) {
                businessKey = pi.getBusinessKey();
            }
        } catch (Exception ignore) {
            // 运行时查询失败不阻断脚本执行, businessKey 留空
        }
        Long nodeId = resolveNodeId(processDefId);
        ExecCtx ctx = new ExecCtx(processInstanceId, processDefId, businessKey,
                execution.getCurrentActivityId(), nodeId);

        // 流程变量作为 dataPool(对齐旧 processContext.getData().get("dataPool"))
        Map<String, Object> params = new HashMap<>();
        if (execution.getVariables() != null) {
            params.putAll(execution.getVariables());
        }
        params.put("__curActivity__", execution.getCurrentActivityId());
        params.put("__curPlugin__", "script-" + mode.toLowerCase());

        Map<String, Object> result = executeAndRecord(scriptCode, mode, params, ctx, true);

        // 写回流程变量, 供后续排他/包容网关 UEL 条件读取
        String resultValue = String.valueOf(result.get("resultValue"));
        if ("CONDITION".equals(mode)) {
            execution.setVariable(resultVar, Boolean.parseBoolean(resultValue));
        } else {
            execution.setVariable(resultVar, resultValue);
        }
        result.put("resultVar", resultVar);
        return result;
    }

    @Override
    public Map<String, Object> testRun(String scriptCode, String modeRaw, Map<String, Object> params) {
        String mode = normalizeMode(modeRaw);
        Map<String, Object> p = params == null ? new HashMap<>() : new HashMap<>(params);
        p.put("__curActivity__", "TEST");
        p.put("__curPlugin__", "script-test");
        // 手动试跑不绑定流程实例, 仍写一条状态便于审计
        ExecCtx ctx = new ExecCtx(null, null, null, "TEST", null);
        return executeAndRecord(scriptCode, mode, p, ctx, false);
    }

    @Override
    public List<WfPluginStatus> listByInstance(String processInstanceId) {
        // 阶段14e: 按实例查询前做节点授权校验(开关开启且非 admin)
        assertPluginInstanceAccessible(processInstanceId);
        return pluginStatusMapper.selectList(new LambdaQueryWrapper<WfPluginStatus>()
                .eq(WfPluginStatus::getProcessInstanceId, processInstanceId)
                .orderByAsc(WfPluginStatus::getPluginStartTime)
                .orderByAsc(WfPluginStatus::getId));
    }

    @Override
    public PageResult<WfPluginStatus> page(long pageNum, long pageSize, String processInstanceId,
                                           Long nodeId, Integer status, String pluginCode) {
        // 阶段14e: 显式 nodeId 越权始终拦截(10003)
        dataScopeHelper.checkNodeAccessible(nodeId);
        LambdaQueryWrapper<WfPluginStatus> w = new LambdaQueryWrapper<>();
        if (hasText(processInstanceId)) {
            w.eq(WfPluginStatus::getProcessInstanceId, processInstanceId.trim());
        }
        if (nodeId != null) {
            w.eq(WfPluginStatus::getNodeId, nodeId);
        }
        if (status != null) {
            w.eq(WfPluginStatus::getStatus, status);
        }
        if (hasText(pluginCode)) {
            w.eq(WfPluginStatus::getPluginCode, pluginCode.trim());
        }
        // 阶段14e: 开关开启且非 admin 时按 node_id/create_by 追加 data_scope 行级过滤
        dataScopeHelper.applyDataScope(w, nodeId, "node_id", "create_by");
        w.orderByDesc(WfPluginStatus::getPluginStartTime).orderByDesc(WfPluginStatus::getId);
        Page<WfPluginStatus> page = pluginStatusMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return PageResult.of(page);
    }

    @Override
    public List<WfPluginStatus> resolveByNodeFormArticle(Long nodeId, Long formId, String articleId) {
        // 阶段14e: 显式 nodeId 越权始终拦截; 最终 listByInstance 还会做实例级节点校验
        dataScopeHelper.checkNodeAccessible(nodeId);
        String instanceId = null;
        // 1) articleId 作为业务键查最新历史实例(旧 nodeId+formId+articleId 反查 CmppProcessContext)
        if (hasText(articleId)) {
            List<String> ids = jdbcTemplate.queryForList(
                    "SELECT PROC_INST_ID_ FROM ACT_HI_PROCINST WHERE BUSINESS_KEY_ = ? " +
                            "ORDER BY START_TIME_ DESC LIMIT 1", String.class, articleId.trim());
            if (!ids.isEmpty()) {
                instanceId = ids.get(0);
            }
        }
        // 2) 未命中且给了 nodeId/formId: 经 wf_process_ext 定位流程定义, 再查该定义最新实例
        if (instanceId == null && (nodeId != null || formId != null)) {
            LambdaQueryWrapper<WfProcessExt> w = new LambdaQueryWrapper<>();
            if (nodeId != null) {
                w.eq(WfProcessExt::getNodeId, nodeId);
            }
            if (formId != null) {
                w.eq(WfProcessExt::getFormId, formId);
            }
            w.orderByDesc(WfProcessExt::getUpdateTime).last("limit 1");
            WfProcessExt ext = processExtMapper.selectOne(w);
            if (ext != null && hasText(ext.getProcessDefId())) {
                List<String> ids = jdbcTemplate.queryForList(
                        "SELECT PROC_INST_ID_ FROM ACT_HI_PROCINST WHERE PROC_DEF_ID_ = ? " +
                                "ORDER BY START_TIME_ DESC LIMIT 1", String.class, ext.getProcessDefId());
                if (!ids.isEmpty()) {
                    instanceId = ids.get(0);
                }
            }
        }
        if (instanceId == null) {
            return List.of();
        }
        return listByInstance(instanceId);
    }

    /** 阶段14e: 按实例查插件状态前的节点授权校验(开关开启且非 admin); admin/开关关直接放行 */
    private void assertPluginInstanceAccessible(String processInstanceId) {
        if (dataScopeHelper.isAdmin() || !dataScopeHelper.isIsolationEnabled() || !hasText(processInstanceId)) {
            return;
        }
        List<Long> visible = dataScopeHelper.authorizedNodeIds();
        if (visible == null) {
            visible = List.of(dataScopeHelper.currentNodeId());
        }
        List<String> pdIds = jdbcTemplate.queryForList(
                "SELECT PROC_DEF_ID_ FROM ACT_HI_PROCINST WHERE PROC_INST_ID_ = ? LIMIT 1",
                String.class, processInstanceId);
        Long nodeId = null;
        if (!pdIds.isEmpty()) {
            WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                    .eq(WfProcessExt::getProcessDefId, pdIds.get(0)).last("limit 1"));
            nodeId = ext == null ? null : ext.getNodeId();
        }
        if (nodeId == null || !visible.contains(nodeId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该实例插件状态(节点数据隔离)");
        }
    }

    // ==================== 核心执行 ====================

    /**
     * 执行脚本条件并写插件状态(独立事务)。
     *
     * @param throwOnError true=引擎内调用, 失败抛 FlowableException 中断服务任务;
     *                     false=手动试跑, 失败返回 status=2 结果供前端展示
     */
    private Map<String, Object> executeAndRecord(String scriptCode, String mode, Map<String, Object> params,
                                                  ExecCtx ctx, boolean throwOnError) {
        String code = loadScriptSource(scriptCode);

        // 1) 状态置 1 运行中(独立事务提交, 后续异常不回滚)
        WfPluginStatus status = new WfPluginStatus();
        status.setProcessInstanceId(ctx.processInstanceId());
        status.setProcessDefId(ctx.processDefId());
        status.setBusinessKey(ctx.businessKey());
        status.setNodeId(ctx.nodeId());
        status.setActivityId(ctx.activityId());
        status.setPluginDefId(scriptCode);
        status.setPluginCode("script-" + mode.toLowerCase());
        status.setScriptCodes(scriptCode);
        status.setStatus(STATUS_RUNNING);
        status.setPluginStartTime(LocalDateTime.now());
        insertStatusNewTx(status);

        // 2) 沙箱执行(包装源码兼容旧 dataPool.flag / __condition__ 副作用写法)
        long t0 = System.currentTimeMillis();
        ScriptSandboxExecutor.ExecResult exec;
        try {
            exec = sandboxExecutor.execute(wrapForLegacyDataPool(code), params, SCRIPT_TIMEOUT_MS);
        } catch (Exception e) {
            exec = new ScriptSandboxExecutor.ExecResult();
            exec.status = "FAIL";
            exec.errorMessage = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            exec.costMs = System.currentTimeMillis() - t0;
        }
        long cost = System.currentTimeMillis() - t0;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pluginStatusId", status.getId());
        out.put("mode", mode);
        out.put("scriptCode", scriptCode);
        out.put("costMs", cost);
        out.put("stdoutText", exec.stdoutText);

        // 3) 失败: 状态置 2 异常(对齐旧 modifyExceptionPluginStatus)
        if (!"SUCCESS".equals(exec.status)) {
            String errMsg = exec.errorMessage == null ? "脚本执行失败" : exec.errorMessage;
            status.setStatus(STATUS_ERROR);
            status.setErrorMessage(truncate(errMsg, ERROR_MSG_MAX));
            status.setCostMs(cost);
            status.setPluginEndTime(LocalDateTime.now());
            updateStatusNewTx(status);
            out.put("status", STATUS_ERROR);
            out.put("errorMessage", errMsg);
            log.warn("[阶段14d] 插件脚本执行失败 script={} mode={} err={}", scriptCode, mode, errMsg);
            if (throwOnError) {
                // 对齐旧系统异常时挂起/中断流程, 不静默走错分支; 审计已由 REQUIRES_NEW 保留
                throw new FlowableException("脚本条件插件执行失败[" + scriptCode + "]: " + errMsg);
            }
            return out;
        }

        // 4) 成功: 解析返回值(CONDITION 布尔 / SWITCH 字符串)
        String raw = exec.resultText == null ? "" : exec.resultText.trim();
        String resultValue;
        if ("CONDITION".equals(mode)) {
            if (raw.isEmpty()) {
                String msg = "CONDITION 模式脚本未返回布尔值(请 return true/false, 或写 dataPool.flag)";
                status.setStatus(STATUS_ERROR);
                status.setErrorMessage(msg);
                status.setCostMs(cost);
                status.setPluginEndTime(LocalDateTime.now());
                updateStatusNewTx(status);
                out.put("status", STATUS_ERROR);
                out.put("errorMessage", msg);
                if (throwOnError) {
                    throw new FlowableException(msg);
                }
                return out;
            }
            resultValue = String.valueOf(Boolean.parseBoolean(raw));
        } else {
            if (raw.isEmpty()) {
                String msg = "SWITCH 模式脚本未返回分支 key(请 return 字符串, 或写 dataPool.__condition__)";
                status.setStatus(STATUS_ERROR);
                status.setErrorMessage(msg);
                status.setCostMs(cost);
                status.setPluginEndTime(LocalDateTime.now());
                updateStatusNewTx(status);
                out.put("status", STATUS_ERROR);
                out.put("errorMessage", msg);
                if (throwOnError) {
                    throw new FlowableException(msg);
                }
                return out;
            }
            resultValue = raw;
        }

        // 5) 状态置 3 正常终止(对齐旧 modifyNormalTerminatedPluginStatus)
        status.setStatus(STATUS_NORMAL);
        status.setResultValue(truncate(resultValue, RESULT_MAX));
        status.setCostMs(cost);
        status.setPluginEndTime(LocalDateTime.now());
        updateStatusNewTx(status);

        out.put("status", STATUS_NORMAL);
        out.put("resultValue", resultValue);
        return out;
    }

    /** 加载脚本源码: inline: 前缀直接作为源码, 否则按 scriptCode 查启用中的 scr_script_def */
    private String loadScriptSource(String scriptCode) {
        if (!hasText(scriptCode)) {
            throw new FlowableException("脚本编码不能为空");
        }
        if (scriptCode.startsWith("inline:")) {
            return scriptCode.substring("inline:".length());
        }
        ScriptDef def = scriptDefMapper.selectOne(new LambdaQueryWrapper<ScriptDef>()
                .eq(ScriptDef::getScriptCode, scriptCode.trim())
                .eq(ScriptDef::getStatus, 1)
                .last("limit 1"));
        if (def == null || !hasText(def.getContent())) {
            throw new FlowableException("脚本不存在或已停用: " + scriptCode);
        }
        return def.getContent();
    }

    /**
     * 包装用户脚本: 显式 return 优先(IIFE 立即返回); 未 return 时兼容旧脚本写
     * dataPool.__condition__ / dataPool.flag 的副作用写法, 末尾提取返回。
     */
    private String wrapForLegacyDataPool(String code) {
        return "(function(){\n" + code + "\n"
                + ";try{if(typeof dataPool!=='undefined'&&dataPool){"
                + "if(dataPool.__condition__!==undefined)return dataPool.__condition__;"
                + "if(dataPool.flag!==undefined)return dataPool.flag;}}catch(e){}\n"
                + "return undefined;\n})()";
    }

    /** 按流程定义 ID 经 wf_process_ext 解析所属节点(类租户隔离) */
    private Long resolveNodeId(String processDefId) {
        if (!hasText(processDefId)) {
            return null;
        }
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessDefId, processDefId)
                .last("limit 1"));
        return ext == null ? null : ext.getNodeId();
    }

    private String normalizeMode(String modeRaw) {
        String mode = hasText(modeRaw) ? modeRaw.trim().toUpperCase() : "CONDITION";
        return "SWITCH".equals(mode) ? "SWITCH" : "CONDITION";
    }

    private void insertStatusNewTx(WfPluginStatus status) {
        txTemplate.executeWithoutResult(s -> pluginStatusMapper.insert(status));
    }

    private void updateStatusNewTx(WfPluginStatus status) {
        txTemplate.executeWithoutResult(s -> pluginStatusMapper.updateById(status));
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 执行上下文(流程实例/定义/业务键/活动/节点) */
    private record ExecCtx(String processInstanceId, String processDefId, String businessKey,
                            String activityId, Long nodeId) {
    }
}
