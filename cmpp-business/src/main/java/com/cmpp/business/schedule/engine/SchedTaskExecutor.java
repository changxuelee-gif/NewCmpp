package com.cmpp.business.schedule.engine;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.schedule.entity.SchedTask;
import com.cmpp.business.schedule.entity.SchedTaskLog;
import com.cmpp.business.schedule.mapper.SchedTaskLogMapper;
import com.cmpp.business.schedule.mapper.SchedTaskMapper;
import com.cmpp.business.script.engine.ScriptSandboxExecutor;
import com.cmpp.business.script.engine.ScriptSandboxExecutor.ExecResult;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.mapper.ScriptDefMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 定时任务执行器(阶段9a)。
 * <p>开发者: licx 2026-12。负责任务的一次完整执行: 写 running 日志 → 解析脚本 →
 * 调用阶段7 Rhino 沙箱执行 → 回写 success/failed 日志与任务计数/下次触发时间。
 * 调度线程与手动触发共用本执行器, 保证执行口径一致。</p>
 *
 * @author licx
 */
@Component
@RequiredArgsConstructor
public class SchedTaskExecutor {

    private static final Logger log = LoggerFactory.getLogger(SchedTaskExecutor.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RESULT_LEN = 20_000;
    private static final int MAX_ERROR_LEN = 4_000;

    private final SchedTaskMapper taskMapper;
    private final SchedTaskLogMapper taskLogMapper;
    private final ScriptDefMapper scriptDefMapper;
    private final ScriptSandboxExecutor sandboxExecutor;

    /**
     * 执行一次任务。
     *
     * @param taskId      任务ID
     * @param triggerType manual / schedule
     * @param operator    操作人(调度触发为 system)
     * @return 执行日志(含状态/结果/耗时)
     */
    public SchedTaskLog executeOnce(Long taskId, String triggerType, String operator) {
        SchedTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new IllegalArgumentException("定时任务不存在: " + taskId);
        }
        LocalDateTime start = LocalDateTime.now();

        SchedTaskLog taskLog = new SchedTaskLog();
        taskLog.setTaskId(taskId);
        taskLog.setTaskName(task.getTaskName());
        taskLog.setTriggerType(triggerType == null ? "manual" : triggerType);
        taskLog.setStatus("running");
        taskLog.setStartTime(start);
        taskLog.setOperator(operator);
        taskLogMapper.insert(taskLog);

        String status = "success";
        String resultText = null;
        String errorMessage = null;
        long costMs = 0;

        try {
            String code = wrapForTask(resolveScript(task));
            Map<String, Object> params = parseParams(task.getParamsJson());
            ExecResult result = sandboxExecutor.execute(code, params, 15_000L);
            costMs = result.costMs;
            resultText = result.resultText;
            // 沙箱执行异常会写入 errorMessage; 有错误信息即判定失败
            if (result.errorMessage != null && !result.errorMessage.isBlank()) {
                status = "failed";
                errorMessage = result.errorMessage;
            }
        } catch (Exception e) {
            status = "failed";
            errorMessage = e.getMessage();
            log.warn("[阶段9a] 任务执行异常 task={}: {}", task.getTaskName(), e.getMessage(), e);
        }

        LocalDateTime end = LocalDateTime.now();
        taskLog.setStatus(status);
        taskLog.setEndTime(end);
        taskLog.setCostMs(costMs > 0 ? costMs : Duration.between(start, end).toMillis());
        taskLog.setResultText(truncate(resultText, MAX_RESULT_LEN));
        taskLog.setErrorMessage(truncate(errorMessage, MAX_ERROR_LEN));
        taskLogMapper.updateById(taskLog);

        // 回写任务累计计数与最近/下次触发时间
        task.setLastFireTime(end);
        task.setRunCount(nz(task.getRunCount()) + 1);
        if ("success".equals(status)) {
            task.setSuccessCount(nz(task.getSuccessCount()) + 1);
        } else {
            task.setFailCount(nz(task.getFailCount()) + 1);
        }
        try {
            if (task.getCronExpr() != null && CronExpression.isValidExpression(task.getCronExpr())) {
                task.setNextFireTime(CronExpression.parse(task.getCronExpr()).next(end));
            }
        } catch (Exception ignore) {
            // cron 非法时不影响执行结果落库
        }
        taskMapper.updateById(task);
        return taskLog;
    }

    /** 解析任务脚本: 优先绑定的阶段7脚本, 其次任务内联源码。 */
    private String resolveScript(SchedTask task) {
        if (task.getScriptId() != null) {
            ScriptDef def = scriptDefMapper.selectById(task.getScriptId());
            if (def != null && def.getContent() != null && !def.getContent().isBlank()) {
                return def.getContent();
            }
        }
        if (task.getScriptContent() != null && !task.getScriptContent().isBlank()) {
            return task.getScriptContent();
        }
        throw new IllegalStateException("任务未配置可执行脚本(script_id 与 script_content 均为空)");
    }

    /**
     * 兼容旧任务脚本: 若源码含 return 关键字, 包成立即执行函数, 使顶层 return 合法;
     * 裸表达式脚本(无 return)保持原样, 由 Rhino evaluateString 返回最后表达式值。
     * 开发者: licx 2026-12。
     */
    private String wrapForTask(String code) {
        if (code == null) {
            return code;
        }
        if (code.matches("(?s).*\\breturn\\b.*")) {
            return "(function(){\n" + code + "\n})()";
        }
        return code;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseParams(String paramsJson) {
        if (paramsJson == null || paramsJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> map = JSON.readValue(paramsJson, Map.class);
            return map == null ? new LinkedHashMap<>() : map;
        } catch (Exception e) {
            log.warn("[阶段9a] 任务参数 JSON 解析失败, 按空参数执行: {}", e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    private int nz(Integer v) {
        return v == null ? 0 : v;
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
