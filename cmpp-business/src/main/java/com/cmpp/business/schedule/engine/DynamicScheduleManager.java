package com.cmpp.business.schedule.engine;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.schedule.entity.SchedTask;
import com.cmpp.business.schedule.mapper.SchedTaskMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * 动态调度管理器(阶段9a)。
 * <p>开发者: licx 2026-12。基于 Spring {@link ThreadPoolTaskScheduler} + {@link CronTrigger}
 * 实现任务的动态注册/取消/刷新, 替代旧系统缺失 jar 的 Quartz 依赖:
 * <ul>
 *   <li>应用启动后自动恢复 status=1 的任务;</li>
 *   <li>任务新增/修改/启停时调用 {@link #refresh(SchedTask)} 热更新调度;</li>
 *   <li>任务删除时 {@link #unregister(Long)} 取消调度;</li>
 *   <li>调度触发后交由 {@link SchedTaskExecutor} 执行并写日志。</li>
 * </ul>
 * 注意: Spring Cron 为 6 字段(秒 分 时 日 月 周), 不支持 Quartz 的 '?' 与年字段。</p>
 *
 * @author licx
 */
@Component
public class DynamicScheduleManager {

    private static final Logger log = LoggerFactory.getLogger(DynamicScheduleManager.class);

    private final SchedTaskMapper taskMapper;
    private final SchedTaskExecutor executor;
    private ThreadPoolTaskScheduler scheduler;
    private final Map<Long, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();

    public DynamicScheduleManager(SchedTaskMapper taskMapper, SchedTaskExecutor executor) {
        this.taskMapper = taskMapper;
        this.executor = executor;
    }

    @PostConstruct
    public void init() {
        scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("cmpp-sched-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(20);
        scheduler.initialize();

        // 重启后恢复启用中的任务
        List<SchedTask> enabled = taskMapper.selectList(
                new LambdaQueryWrapper<SchedTask>().eq(SchedTask::getStatus, 1));
        for (SchedTask task : enabled) {
            try {
                register(task);
            } catch (Exception e) {
                log.warn("[阶段9a] 恢复调度失败 task={} cron={}: {}", task.getTaskName(), task.getCronExpr(), e.getMessage());
            }
        }
        log.info("[阶段9a] 动态调度管理器初始化完成, 恢复启用任务 {} 个", enabled.size());
    }

    /** 注册(或刷新)一个任务的调度; status!=1 或 cron 非法时仅取消/抛错。 */
    public synchronized void register(SchedTask task) {
        unregister(task.getId());
        if (task.getStatus() == null || task.getStatus() != 1) {
            return;
        }
        String cron = task.getCronExpr();
        if (cron == null || cron.isBlank() || !CronExpression.isValidExpression(cron)) {
            throw new IllegalArgumentException("非法 Spring Cron 表达式(6 字段: 秒 分 时 日 月 周): " + cron);
        }
        ScheduledFuture<?> future = scheduler.schedule(
                () -> {
                    try {
                        executor.executeOnce(task.getId(), "schedule", "system");
                    } catch (Exception e) {
                        log.error("[阶段9a] 调度执行异常 taskId={} name={}", task.getId(), task.getTaskName(), e);
                    }
                },
                new CronTrigger(cron));
        futures.put(task.getId(), future);

        // 回写下次触发时间(仅展示用, 实际触发由 CronTrigger 计算)
        try {
            LocalDateTime next = CronExpression.parse(cron).next(LocalDateTime.now());
            SchedTask update = new SchedTask();
            update.setId(task.getId());
            update.setNextFireTime(next);
            taskMapper.updateById(update);
        } catch (Exception ignore) {
            // 忽略回写失败
        }
        log.info("[阶段9a] 任务已注册调度 id={} name={} cron={}", task.getId(), task.getTaskName(), cron);
    }

    /** 取消任务调度。 */
    public synchronized void unregister(Long taskId) {
        ScheduledFuture<?> future = futures.remove(taskId);
        if (future != null) {
            future.cancel(false);
        }
    }

    /** 任务变更后刷新调度(先取消再注册)。 */
    public void refresh(SchedTask task) {
        register(task);
    }

    /** 当前已注册调度的任务数(监控/自检用)。 */
    public int activeCount() {
        return futures.size();
    }

    @PreDestroy
    public void shutdown() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }
}
