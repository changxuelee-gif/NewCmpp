package com.cmpp.business.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.common.result.PageResult;
import com.cmpp.business.schedule.engine.DynamicScheduleManager;
import com.cmpp.business.schedule.engine.SchedTaskExecutor;
import com.cmpp.business.schedule.entity.SchedTask;
import com.cmpp.business.schedule.entity.SchedTaskLog;
import com.cmpp.business.schedule.mapper.SchedTaskLogMapper;
import com.cmpp.business.schedule.mapper.SchedTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 定时任务服务(阶段9a)。
 * <p>开发者: licx 2026-12。负责任务 CRUD、启停、手动执行、执行日志分页,
 * 以及把阶段6 归档的旧 cmpp_task(wf_legacy_schedule_task) 转换为默认停用的可执行任务。</p>
 *
 * @author licx
 */
@Service
@RequiredArgsConstructor
public class SchedTaskService {

    private final SchedTaskMapper taskMapper;
    private final SchedTaskLogMapper taskLogMapper;
    private final DynamicScheduleManager scheduleManager;
    private final SchedTaskExecutor executor;
    private final JdbcTemplate jdbcTemplate;

    public PageResult<SchedTask> page(long pageNum, long pageSize, String keyword, Integer status, String source) {
        Page<SchedTask> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SchedTask> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(SchedTask::getTaskName, keyword)
                    .or().like(SchedTask::getTaskCode, keyword)
                    .or().like(SchedTask::getCronExpr, keyword));
        }
        if (status != null) {
            qw.eq(SchedTask::getStatus, status);
        }
        if (source != null && !source.isBlank()) {
            qw.eq(SchedTask::getSource, source);
        }
        qw.orderByDesc(SchedTask::getId);
        taskMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    public SchedTask getById(Long id) {
        return taskMapper.selectById(id);
    }

    public Long create(SchedTask task, Long operatorId) {
        task.setId(null);
        task.setRunCount(0);
        task.setSuccessCount(0);
        task.setFailCount(0);
        if (task.getStatus() == null) {
            task.setStatus(0);
        }
        if (task.getTaskGroup() == null || task.getTaskGroup().isBlank()) {
            task.setTaskGroup("DEFAULT");
        }
        if (task.getSource() == null) {
            task.setSource("manual");
        }
        // 启用态必须先校验 Cron, 避免 insert 后注册失败造成状态不一致
        if (task.getStatus() != null && task.getStatus() == 1
                && (task.getCronExpr() == null || !CronExpression.isValidExpression(task.getCronExpr()))) {
            throw new IllegalArgumentException("启用状态下 Cron 表达式必须合法(6 段: 秒 分 时 日 月 周): " + task.getCronExpr());
        }
        // 业务编码唯一性(仅未删除范围; 数据库层为普通索引, 逻辑删除后编码可复用)
        if (task.getTaskCode() != null && !task.getTaskCode().isBlank()) {
            Long dup = taskMapper.selectCount(new LambdaQueryWrapper<SchedTask>()
                    .eq(SchedTask::getTaskCode, task.getTaskCode().trim()));
            if (dup != null && dup > 0) {
                throw new IllegalArgumentException("任务编码已存在: " + task.getTaskCode());
            }
            task.setTaskCode(task.getTaskCode().trim());
        }
        task.setCreateBy(operatorId);
        task.setCreateTime(LocalDateTime.now());
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.insert(task);
        if (task.getStatus() == 1) {
            scheduleManager.register(task);
        }
        return task.getId();
    }

    public void update(SchedTask task, Long operatorId) {
        SchedTask exist = taskMapper.selectById(task.getId());
        if (exist == null) {
            throw new IllegalArgumentException("任务不存在: " + task.getId());
        }
        task.setUpdateBy(operatorId);
        task.setUpdateTime(LocalDateTime.now());
        // 启用态必须校验合并后的 Cron 合法, 避免 update 提交后 refresh 注册失败
        String effectiveCron = task.getCronExpr() != null ? task.getCronExpr() : exist.getCronExpr();
        Integer effectiveStatus = task.getStatus() != null ? task.getStatus() : exist.getStatus();
        if (effectiveStatus != null && effectiveStatus == 1
                && (effectiveCron == null || !CronExpression.isValidExpression(effectiveCron))) {
            throw new IllegalArgumentException("启用状态下 Cron 表达式必须合法(6 段): " + effectiveCron);
        }
        // 业务编码唯一性(排除自身, 仅未删除范围)
        if (task.getTaskCode() != null && !task.getTaskCode().isBlank()) {
            Long dup = taskMapper.selectCount(new LambdaQueryWrapper<SchedTask>()
                    .eq(SchedTask::getTaskCode, task.getTaskCode().trim())
                    .ne(SchedTask::getId, task.getId()));
            if (dup != null && dup > 0) {
                throw new IllegalArgumentException("任务编码已存在: " + task.getTaskCode());
            }
            task.setTaskCode(task.getTaskCode().trim());
        }
        // 计数与来源不允许通过编辑接口覆盖
        task.setRunCount(exist.getRunCount());
        task.setSuccessCount(exist.getSuccessCount());
        task.setFailCount(exist.getFailCount());
        task.setSource(exist.getSource());
        task.setLegacyId(exist.getLegacyId());
        taskMapper.updateById(task);
        scheduleManager.refresh(taskMapper.selectById(task.getId()));
    }

    public void delete(Long id) {
        scheduleManager.unregister(id);
        taskMapper.deleteById(id);
    }

    public void enable(Long id) {
        SchedTask task = taskMapper.selectById(id);
        if (task == null) {
            throw new IllegalArgumentException("任务不存在: " + id);
        }
        if (task.getCronExpr() == null || !CronExpression.isValidExpression(task.getCronExpr())) {
            throw new IllegalArgumentException("Cron 表达式非法, 无法启用(需 6 段: 秒 分 时 日 月 周): " + task.getCronExpr());
        }
        task.setStatus(1);
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.updateById(task);
        scheduleManager.register(task);
    }

    public void disable(Long id) {
        SchedTask task = taskMapper.selectById(id);
        if (task == null) {
            throw new IllegalArgumentException("任务不存在: " + id);
        }
        task.setStatus(0);
        task.setNextFireTime(null);
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.updateById(task);
        scheduleManager.unregister(id);
    }

    /** 手动立即执行一次(不依赖 cron 调度)。 */
    public SchedTaskLog runNow(Long id, String operator) {
        return executor.executeOnce(id, "manual", operator);
    }

    public PageResult<SchedTaskLog> logsPage(Long taskId, long pageNum, long pageSize) {
        Page<SchedTaskLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SchedTaskLog> qw = new LambdaQueryWrapper<>();
        if (taskId != null) {
            qw.eq(SchedTaskLog::getTaskId, taskId);
        }
        qw.orderByDesc(SchedTaskLog::getId);
        taskLogMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    /** 顶部统计卡片。 */
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", taskMapper.selectCount(null));
        m.put("enabled", taskMapper.selectCount(new LambdaQueryWrapper<SchedTask>().eq(SchedTask::getStatus, 1)));
        m.put("running", scheduleManager.activeCount());
        m.put("todayLogs", taskLogMapper.selectCount(new LambdaQueryWrapper<SchedTaskLog>()
                .ge(SchedTaskLog::getStartTime, LocalDateTime.now().toLocalDate().atStartOfDay())));
        m.put("failedLogs", taskLogMapper.selectCount(new LambdaQueryWrapper<SchedTaskLog>().eq(SchedTaskLog::getStatus, "failed")));
        return m;
    }

    /**
     * 从阶段6 归档表 wf_legacy_schedule_task(旧 cmpp_task 477 条) 转换为可执行任务。
     * 安全策略: 导入后一律 status=0(停用), 旧 Quartz cron 可能与 Spring 6 字段不兼容,
     * 需用户在编辑页校正 cron 并绑定脚本后再启用; 按 legacy_id 幂等, 已存在则跳过。
     */
    public Map<String, Object> importFromLegacyArchive() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT legacy_id, task_name, task_group, exp, status, script, node_id, creator, " +
                        "run_count, repeat_count, repeat_interval, start_time, end_time " +
                        "FROM wf_legacy_schedule_task WHERE deleted = 0");
        int created = 0, skipped = 0;
        for (Map<String, Object> r : rows) {
            String legacyId = str(r.get("legacy_id"));
            Long exists = taskMapper.selectCount(new LambdaQueryWrapper<SchedTask>()
                    .eq(SchedTask::getLegacyId, legacyId));
            if (exists != null && exists > 0) {
                skipped++;
                continue;
            }
            SchedTask t = new SchedTask();
            t.setTaskName(str(r.get("task_name")));
            t.setTaskGroup(strOr(r.get("task_group"), "LEGACY"));
            // 旧 exp 为 Quartz 风格(可能含 ?/年), 原样保留供参考; 停用状态不会被调度
            t.setCronExpr(strOr(r.get("exp"), "0 0 0 * * *"));
            t.setTaskType(1);
            t.setScriptContent(str(r.get("script")));
            t.setStatus(0);
            t.setNodeId(toLong(r.get("node_id")));
            t.setRunCount(toInt(r.get("run_count")));
            t.setSource("legacy_import");
            t.setLegacyId(legacyId);
            t.setRemark("由旧 cmpp_task 归档导入, 需校正 Cron(Spring 6字段)并绑定脚本后启用; 旧创建人=" + str(r.get("creator")));
            t.setCreateTime(LocalDateTime.now());
            t.setUpdateTime(LocalDateTime.now());
            taskMapper.insert(t);
            created++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", rows.size());
        result.put("created", created);
        result.put("skipped", skipped);
        return result;
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private String strOr(Object o, String def) {
        String s = str(o);
        return (s == null || s.isBlank()) ? def : s;
    }

    private Long toLong(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(o)); } catch (Exception e) { return null; }
    }

    private Integer toInt(Object o) {
        if (o == null) return 0;
        if (o instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return 0; }
    }
}
