-- =====================================================================
-- CMPP 阶段9a 平台支撑: 可执行定时任务调度中心 + 监控指标时序日志
-- 开发者: licx 2026-12 全新重构(greenfield, 脱离旧 Quartz/缺失 jar)
-- 说明:
--   1) sched_task        新系统可执行调度任务(Spring Cron 动态调度 + 阶段7 脚本沙箱执行)
--                         旧 cmpp_task(477) 已在阶段6 归档至 wf_legacy_schedule_task, 不重复迁移;
--                         本表演示/新建任务可经"从旧归档导入"生成默认停用的可执行任务。
--   2) sched_task_log    任务每次执行的流水(手动/调度触发、成功/失败、耗时、结果/异常)。
--   3) monitor_metric_log 监控指标时序, 迁移旧 cmpp_monitor_log(13721 条, taskName+result+issueDate)。
-- =====================================================================

CREATE TABLE IF NOT EXISTS `sched_task` (
  `id`              BIGINT       NOT NULL COMMENT '雪花ID',
  `task_name`       VARCHAR(100) NOT NULL COMMENT '任务名称',
  `task_group`      VARCHAR(100) NOT NULL DEFAULT 'DEFAULT' COMMENT '任务组',
  `task_code`       VARCHAR(64)  DEFAULT NULL COMMENT '业务编码(唯一, 可空)',
  `cron_expr`       VARCHAR(120) NOT NULL COMMENT 'Spring Cron 表达式(秒 分 时 日 月 周)',
  `task_type`       TINYINT      NOT NULL DEFAULT 1 COMMENT '1=脚本任务 2=内置任务(预留)',
  `script_id`       BIGINT       DEFAULT NULL COMMENT '绑定阶段7脚本 scr_script_def.id',
  `script_content`  MEDIUMTEXT   COMMENT '脚本源码(优先取 script_id, 否则用本字段)',
  `params_json`     TEXT         COMMENT '执行参数 JSON',
  `status`          TINYINT      NOT NULL DEFAULT 0 COMMENT '0=停用 1=启用',
  `node_id`         BIGINT       DEFAULT NULL COMMENT '所属节点(对应 sys_node)',
  `last_fire_time`  DATETIME     DEFAULT NULL COMMENT '最近一次触发时间',
  `next_fire_time`  DATETIME     DEFAULT NULL COMMENT '下一次预计触发时间',
  `run_count`       INT          NOT NULL DEFAULT 0 COMMENT '累计执行次数',
  `success_count`   INT          NOT NULL DEFAULT 0 COMMENT '成功次数',
  `fail_count`      INT          NOT NULL DEFAULT 0 COMMENT '失败次数',
  `remark`          VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `source`          VARCHAR(20)  NOT NULL DEFAULT 'manual' COMMENT 'manual=手工新建 legacy_import=旧归档导入',
  `legacy_id`       VARCHAR(40)  DEFAULT NULL COMMENT '旧 cmpp_task.id(归档导入关联)',
  `create_by`       BIGINT       DEFAULT NULL,
  `update_by`       BIGINT       DEFAULT NULL,
  `create_time`     DATETIME     DEFAULT NULL,
  `update_time`     DATETIME     DEFAULT NULL,
  `deleted`         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_task_code` (`task_code`),
  KEY `idx_status` (`status`),
  KEY `idx_node` (`node_id`),
  KEY `idx_legacy` (`legacy_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='可执行定时任务(阶段9a)';

CREATE TABLE IF NOT EXISTS `sched_task_log` (
  `id`            BIGINT      NOT NULL COMMENT '雪花ID',
  `task_id`       BIGINT      NOT NULL COMMENT '任务ID',
  `task_name`     VARCHAR(100) DEFAULT NULL COMMENT '任务名称(冗余)',
  `trigger_type`  VARCHAR(16) NOT NULL DEFAULT 'manual' COMMENT 'manual=手动 schedule=调度',
  `status`        VARCHAR(16) NOT NULL DEFAULT 'running' COMMENT 'running/success/failed',
  `start_time`    DATETIME    NOT NULL COMMENT '开始时间',
  `end_time`      DATETIME    DEFAULT NULL COMMENT '结束时间',
  `cost_ms`       BIGINT      DEFAULT 0 COMMENT '耗时毫秒',
  `result_text`   MEDIUMTEXT  COMMENT '执行结果文本',
  `error_message` MEDIUMTEXT  COMMENT '异常信息',
  `operator`      VARCHAR(64) DEFAULT NULL COMMENT '操作人(手动触发时)',
  PRIMARY KEY (`id`),
  KEY `idx_task` (`task_id`),
  KEY `idx_start` (`start_time`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='定时任务执行日志(阶段9a)';

CREATE TABLE IF NOT EXISTS `monitor_metric_log` (
  `id`            BIGINT        NOT NULL COMMENT '雪花ID',
  `metric_name`   VARCHAR(255)  NOT NULL COMMENT '指标名(旧 cmpp_monitor_log.taskName)',
  `metric_value`  DECIMAL(14,2) NOT NULL DEFAULT 0 COMMENT '指标值(旧 result)',
  `issue_date`    DATETIME      NOT NULL COMMENT '采样时间(旧 issueDate)',
  `details`       VARCHAR(500)  DEFAULT NULL COMMENT '详情(旧 details)',
  `source`        VARCHAR(20)   NOT NULL DEFAULT 'legacy' COMMENT 'legacy=旧库迁移 manual=手工',
  `legacy_id`     VARCHAR(40)   DEFAULT NULL COMMENT '旧 cmpp_monitor_log.id',
  `create_time`   DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_name_date` (`metric_name`, `issue_date`),
  KEY `idx_issue` (`issue_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='监控指标时序日志(阶段9a, 迁移 cmpp_monitor_log)';
