package com.cmpp.business.script.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.mapper.ScriptDefMapper;
import com.cmpp.business.script.mapper.ScriptExecLogMapper;
import com.cmpp.business.script.engine.ScriptSandboxExecutor;
import com.cmpp.business.script.engine.thread.ScriptThreadRegistry;
import com.cmpp.business.script.engine.thread.ScriptThreadState;
import com.cmpp.business.script.service.ScriptExecService;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 脚本执行服务实现(阶段7)。
 * <p>开发者: licx 2026-12。负责取源码、解析入参、调用沙箱、把结果/控制台/异常/耗时写入 scr_script_exec_log。</p>
 *
 * @author licx
 */
@Service
public class ScriptExecServiceImpl implements ScriptExecService {

    private static final long DEFAULT_TIMEOUT_MS = 5000L;
    private static final long MAX_TIMEOUT_MS = 30000L;

    private final ScriptDefMapper scriptDefMapper;
    private final ScriptExecLogMapper execLogMapper;
    private final ScriptSandboxExecutor executor;
    private final JdbcTemplate jdbcTemplate;
    private final ScriptThreadRegistry threadRegistry;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ScriptExecServiceImpl(ScriptDefMapper scriptDefMapper,
                                 ScriptExecLogMapper execLogMapper,
                                 ScriptSandboxExecutor executor,
                                 JdbcTemplate jdbcTemplate,
                                 ScriptThreadRegistry threadRegistry) {
        this.scriptDefMapper = scriptDefMapper;
        this.execLogMapper = execLogMapper;
        this.executor = executor;
        this.jdbcTemplate = jdbcTemplate;
        this.threadRegistry = threadRegistry;
    }

    @Override
    public ScriptExecLog execute(ScriptExecDTO dto, Long operatorId, String operatorName) {
        return execute(dto, operatorId, operatorName, null);
    }

    /**
     * 同步执行核心(阶段18c-1 增加 threadKey): 取源码/解析入参/沙箱执行/落日志。
     * threadKey 非空时沙箱支持协作式中断, 并把执行日志 ID 回填到线程状态。
     */
    private ScriptExecLog execute(ScriptExecDTO dto, Long operatorId, String operatorName, String threadKey) {
        ResolvedScript resolved = resolveScript(dto);
        Map<String, Object> params = parseParams(dto.getParamsJson());

        long timeout = dto.getTimeoutMs() == null ? DEFAULT_TIMEOUT_MS : dto.getTimeoutMs();
        timeout = Math.max(500L, Math.min(MAX_TIMEOUT_MS, timeout));
        String triggerType = "RUN".equalsIgnoreCase(dto.getTriggerType()) ? "RUN" : "DEBUG";

        ScriptSandboxExecutor.ExecResult result = executor.execute(
                resolved.code, params, timeout, threadKey);

        ScriptExecLog log = new ScriptExecLog();
        log.setScriptId(resolved.scriptId);
        log.setScriptCode(resolved.scriptCode);
        // 阶段18b: 记录执行时所属节点(雪花主键), 供运行时按节点授权过滤
        log.setNodeId(dto.getNodeId());
        log.setVersionNo(resolved.versionNo);
        log.setTriggerType(triggerType);
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setParamsJson(dto.getParamsJson());
        log.setResultText(result.resultText);
        log.setStdoutText(result.stdoutText);
        // 阶段18c-1: 手动中断在沙箱层标记为 KILLED, 落库状态沿用该值(前端日志页可识别)
        log.setStatus(result.status);
        log.setErrorMessage(result.errorMessage);
        log.setCostMs(result.costMs);
        log.setCreateTime(LocalDateTime.now());
        execLogMapper.insert(log);

        // 阶段18c-1: 回填线程状态(结束态/日志ID/结果/输出/耗时)
        if (threadKey != null) {
            if (!"SUCCESS".equals(result.status)) {
                // KILLED(手动中断)/TIMEOUT(指令超时)/FAIL(脚本异常) 统一走异常收尾:
                // markError 内部按"是否有中断请求"区分 KILLED(手动停止) 与 ERROR(超时/脚本错误),
                // 再补执行日志 ID/结果摘要/控制台输出/耗时, 避免超时被误标为 FINISHED。
                threadRegistry.markError(threadKey, result.errorMessage);
                ScriptThreadState st = threadRegistry.get(threadKey);
                if (st != null) {
                    st.setExecLogId(log.getId());
                    st.setResultSummary(abbreviate(result.resultText, 2000));
                    st.setStdoutText(abbreviate(result.stdoutText, 8000));
                    st.setCostMs(result.costMs);
                }
            } else {
                threadRegistry.finish(threadKey, log.getId(), result.resultText, result.stdoutText, result.costMs);
            }
        }
        return log;
    }

    @Override
    public ScriptThreadState submitAsync(ScriptExecDTO dto, Long operatorId, String operatorName) {
        ResolvedScript resolved = resolveScript(dto);
        long timeout = dto.getTimeoutMs() == null ? DEFAULT_TIMEOUT_MS : dto.getTimeoutMs();
        timeout = Math.max(500L, Math.min(MAX_TIMEOUT_MS, timeout));
        String triggerType = "RUN".equalsIgnoreCase(dto.getTriggerType()) ? "RUN" : "DEBUG";

        // 对齐老 ScriptStates.getKey2: nodeId + 脚本源码 MD5 片段 + 启动时间戳 + 随机数
        String key = buildThreadKey(dto.getNodeId(), resolved.code);

        ScriptThreadState state = new ScriptThreadState();
        state.setKey(key);
        state.setNodeId(dto.getNodeId());
        state.setScriptId(resolved.scriptId);
        state.setScriptCode(resolved.scriptCode);
        state.setScriptName(resolved.scriptName);
        state.setTriggerType(triggerType);
        state.setOperatorId(operatorId);
        state.setOperatorName(operatorName);
        state.setTimeoutMs(timeout);
        state.setScriptContent(resolved.code);
        state.setParamsJson(dto.getParamsJson());
        state.setStartTime(LocalDateTime.now());
        state.setStatus(ScriptThreadState.Status.RUNNING);

        // 异步执行: 复用同步核心(含落库/中断回填); 异常由注册表兜底 markError
        threadRegistry.submit(state, () -> execute(dto, operatorId, operatorName, key));
        return state;
    }

    @Override
    public List<ScriptThreadState> listThreads(Long nodeId, boolean includeFinished) {
        // 列表查询顺带清理过期结束态(内存态, 重启清空)
        threadRegistry.purgeFinished();
        return threadRegistry.list(nodeId, includeFinished);
    }

    @Override
    public ScriptThreadState getThread(String key) {
        return threadRegistry.get(key);
    }

    @Override
    public int interruptThreads(String keys, String operatorName) {
        return threadRegistry.interrupt(keys, operatorName);
    }

    /** 解析脚本源码与元数据(scriptId 优先, 否则临时 code) */
    private ResolvedScript resolveScript(ScriptExecDTO dto) {
        ResolvedScript r = new ResolvedScript();
        if (dto.getScriptId() != null) {
            ScriptDef def = scriptDefMapper.selectById(dto.getScriptId());
            if (def == null) {
                throw new IllegalArgumentException("脚本不存在: " + dto.getScriptId());
            }
            r.code = def.getContent();
            r.scriptId = def.getId();
            r.scriptCode = def.getScriptCode();
            r.scriptName = def.getScriptName();
            r.versionNo = def.getCurrentVersion();
        } else {
            r.code = dto.getCode();
            if (r.code == null || r.code.isBlank()) {
                throw new IllegalArgumentException("脚本源码不能为空(scriptId 与 code 至少传一个)");
            }
        }
        return r;
    }

    /** 解析入参 JSON 为 Map */
    private Map<String, Object> parseParams(String paramsJson) {
        Map<String, Object> params = new HashMap<>();
        if (paramsJson != null && !paramsJson.isBlank()) {
            try {
                Map<?, ?> parsed = objectMapper.readValue(paramsJson, Map.class);
                for (Map.Entry<?, ?> e : parsed.entrySet()) {
                    params.put(String.valueOf(e.getKey()), e.getValue());
                }
            } catch (Exception e) {
                throw new IllegalArgumentException("入参 paramsJson 不是合法 JSON: " + e.getMessage());
            }
        }
        return params;
    }

    /** 生成线程 key(对齐老 key2: nodeId_md5(code)[8,23]_startTime_random) */
    private String buildThreadKey(Long nodeId, String code) {
        String nodePart = nodeId == null ? "0" : String.valueOf(nodeId);
        String md5Part;
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            String hex = HexFormat.of().formatHex(md.digest(code.getBytes(StandardCharsets.UTF_8)));
            md5Part = hex.length() >= 23 ? hex.substring(8, 23) : hex;
        } catch (Exception e) {
            md5Part = String.valueOf(code.hashCode());
        }
        long ts = System.currentTimeMillis();
        int rand = ThreadLocalRandom.current().nextInt(1000);
        return nodePart + "_" + md5Part + "_" + ts + "_" + rand;
    }

    private String abbreviate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max) + "...(截断)";
    }

    /** 脚本解析结果内部载体 */
    private static class ResolvedScript {
        String code;
        Long scriptId;
        String scriptCode;
        String scriptName;
        Integer versionNo;
    }

    @Override
    public PageResult<ScriptExecLog> logs(long pageNum, long pageSize, Long scriptId, String status) {
        LambdaQueryWrapper<ScriptExecLog> w = new LambdaQueryWrapper<>();
        if (scriptId != null) {
            w.eq(ScriptExecLog::getScriptId, scriptId);
        }
        if (status != null && !status.isBlank()) {
            w.eq(ScriptExecLog::getStatus, status);
        }
        w.orderByDesc(ScriptExecLog::getId);
        Page<ScriptExecLog> page = execLogMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return PageResult.of(page);
    }

    /** 供控制器解析当前用户名(失败回退登录ID) */
    public String resolveOperatorName(Long operatorId) {
        if (operatorId == null) {
            return null;
        }
        try {
            List<String> names = jdbcTemplate.queryForList(
                    "SELECT COALESCE(cn_name, username) FROM sys_user WHERE id = ? AND deleted = 0",
                    String.class, operatorId);
            return names.isEmpty() ? String.valueOf(operatorId) : names.get(0);
        } catch (Exception e) {
            return String.valueOf(operatorId);
        }
    }
}
