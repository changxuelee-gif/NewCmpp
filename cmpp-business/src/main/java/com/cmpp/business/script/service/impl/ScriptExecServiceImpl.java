package com.cmpp.business.script.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.mapper.ScriptDefMapper;
import com.cmpp.business.script.mapper.ScriptExecLogMapper;
import com.cmpp.business.script.engine.ScriptSandboxExecutor;
import com.cmpp.business.script.service.ScriptExecService;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ScriptExecServiceImpl(ScriptDefMapper scriptDefMapper,
                                 ScriptExecLogMapper execLogMapper,
                                 ScriptSandboxExecutor executor,
                                 JdbcTemplate jdbcTemplate) {
        this.scriptDefMapper = scriptDefMapper;
        this.execLogMapper = execLogMapper;
        this.executor = executor;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public ScriptExecLog execute(ScriptExecDTO dto, Long operatorId, String operatorName) {
        String code;
        Long scriptId = null;
        String scriptCode = null;
        Integer versionNo = null;

        if (dto.getScriptId() != null) {
            ScriptDef def = scriptDefMapper.selectById(dto.getScriptId());
            if (def == null) {
                throw new IllegalArgumentException("脚本不存在: " + dto.getScriptId());
            }
            code = def.getContent();
            scriptId = def.getId();
            scriptCode = def.getScriptCode();
            versionNo = def.getCurrentVersion();
        } else {
            code = dto.getCode();
            if (code == null || code.isBlank()) {
                throw new IllegalArgumentException("脚本源码不能为空(scriptId 与 code 至少传一个)");
            }
        }

        // 解析入参 JSON
        Map<String, Object> params = new HashMap<>();
        String paramsJson = dto.getParamsJson();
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

        long timeout = dto.getTimeoutMs() == null ? DEFAULT_TIMEOUT_MS : dto.getTimeoutMs();
        timeout = Math.max(500L, Math.min(MAX_TIMEOUT_MS, timeout));
        String triggerType = "RUN".equalsIgnoreCase(dto.getTriggerType()) ? "RUN" : "DEBUG";

        ScriptSandboxExecutor.ExecResult result = executor.execute(code, params, timeout);

        ScriptExecLog log = new ScriptExecLog();
        log.setScriptId(scriptId);
        log.setScriptCode(scriptCode);
        // 阶段18b: 记录执行时所属节点(雪花主键), 供运行时按节点授权过滤
        log.setNodeId(dto.getNodeId());
        log.setVersionNo(versionNo);
        log.setTriggerType(triggerType);
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setParamsJson(paramsJson);
        log.setResultText(result.resultText);
        log.setStdoutText(result.stdoutText);
        log.setStatus(result.status);
        log.setErrorMessage(result.errorMessage);
        log.setCostMs(result.costMs);
        log.setCreateTime(LocalDateTime.now());
        execLogMapper.insert(log);
        return log;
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
