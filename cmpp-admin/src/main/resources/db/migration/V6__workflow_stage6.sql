-- =====================================================================
-- CMPP 阶段6 工作流语义补全 + 旧工作流历史迁移 (licx 2026-12)
-- 开发者: licx 2026-12 全新重构
-- 说明:
--   1) wf_process_ext 扩展来源/旧定义ID/候选组/会签标记/绑定表单名;
--   2) wf_legacy_process_def 归档旧 cmpp_wf_process_def(12 套自研图形流程);
--   3) wf_legacy_schedule_task 归档旧 cmpp_task(477 条定时调度任务, 非审批实例);
--   4) wf_legacy_system_task 归档旧 cmpp_systask(807 条后台异步任务记录);
--   5) wf_legacy_archive 通用 JSON 归档(cmpp_wf_activity_def/plugin_def/plugin_status/process_context);
--   6) wf_event_log 工作流运行时事件(监听器/认领/转办/委派/会签/发起)。
-- 注意: Flowable 引擎 ACT_* 表由 flowable.database-schema-update=true 自动维护, 本脚本不触碰。
-- =====================================================================

-- 1) 流程定义业务扩展表加列(版本化迁移仅执行一次, 直接 ALTER)
ALTER TABLE wf_process_ext
    ADD COLUMN source            VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT '来源: manual 新建设计 / legacy 旧系统迁移' AFTER status,
    ADD COLUMN legacy_def_id     INT          DEFAULT NULL COMMENT '旧 cmpp_wf_process_def.id' AFTER source,
    ADD COLUMN legacy_node_id    INT          DEFAULT NULL COMMENT '旧节点ID(cmpp_node.id)' AFTER legacy_def_id,
    ADD COLUMN candidate_groups  VARCHAR(500) DEFAULT NULL COMMENT '冗余候选组(逗号分隔 role_code)' AFTER legacy_node_id,
    ADD COLUMN multi_instance    TINYINT      NOT NULL DEFAULT 0 COMMENT '是否含会签多实例: 0否 1是' AFTER candidate_groups,
    ADD COLUMN bind_form_name    VARCHAR(200) DEFAULT NULL COMMENT '绑定表单名称(冗余展示)' AFTER multi_instance;

-- 2) 旧自研流程定义归档(12 套, processDefInfo 原始画布 JSON 原样保留)
CREATE TABLE IF NOT EXISTS wf_legacy_process_def (
    id                BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    legacy_id         INT          NOT NULL COMMENT '旧 cmpp_wf_process_def.id',
    process_name      VARCHAR(255) DEFAULT NULL COMMENT '旧流程名 processName',
    process_title     VARCHAR(255) DEFAULT NULL COMMENT '流程标题 processTitle',
    process_desc      VARCHAR(1000) DEFAULT NULL COMMENT '流程描述 processDesc',
    creator           VARCHAR(255) DEFAULT NULL COMMENT '创建人',
    create_time       DATETIME     DEFAULT NULL COMMENT '旧创建时间',
    recent_modify_time DATETIME    DEFAULT NULL COMMENT '旧最近修改时间',
    node_id           INT          DEFAULT NULL COMMENT '旧所属节点 cmpp_node.id',
    status            TINYINT      DEFAULT NULL COMMENT '旧状态: 1在用 0停用 -1停用(历史)',
    auth_path         VARCHAR(255) DEFAULT NULL COMMENT '授权路径',
    raw_json          LONGTEXT     DEFAULT NULL COMMENT 'processDefInfo 原始图形 JSON',
    migrated_key      VARCHAR(128) DEFAULT NULL COMMENT '迁移后 Flowable processKey(migrated_wf_<id>)',
    deploy_id         VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 部署ID',
    process_def_id    VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 流程定义ID',
    deployed          TINYINT      NOT NULL DEFAULT 0 COMMENT '是否已部署到 Flowable: 0否 1是',
    import_time       DATETIME     DEFAULT NULL COMMENT '导入新系统时间',
    create_by         BIGINT       DEFAULT NULL,
    update_by         BIGINT       DEFAULT NULL,
    update_time       DATETIME     DEFAULT NULL,
    deleted           TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_legacy_def_id (legacy_id),
    KEY idx_wf_legacy_status (status),
    KEY idx_wf_legacy_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧 CMPP 自研工作流定义归档';

-- 3) 旧定时调度任务归档(cmpp_task; 语义对应阶段9 调度中心, 此处只读归档不伪造审批实例)
CREATE TABLE IF NOT EXISTS wf_legacy_schedule_task (
    id              BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    legacy_id       INT          NOT NULL COMMENT '旧 cmpp_task.id',
    task_name       VARCHAR(50)  DEFAULT NULL COMMENT '任务名',
    task_group      VARCHAR(100) DEFAULT NULL COMMENT '任务组',
    start_time      DATETIME     DEFAULT NULL,
    end_time        DATETIME     DEFAULT NULL,
    next_fire_time  DATETIME     DEFAULT NULL,
    repeat_count    INT          DEFAULT NULL COMMENT '重复次数(-1无限)',
    run_count       INT          DEFAULT NULL COMMENT '已运行次数',
    repeat_interval INT          DEFAULT NULL COMMENT '重复间隔(秒)',
    exp             VARCHAR(20)  DEFAULT NULL COMMENT 'cron 表达式',
    status          INT          DEFAULT NULL COMMENT '旧状态',
    script          TEXT         DEFAULT NULL COMMENT '任务脚本',
    type            INT          DEFAULT NULL COMMENT '任务类型',
    node_id         INT          DEFAULT NULL,
    creator         VARCHAR(20)  DEFAULT NULL,
    last_modify_time DATETIME    DEFAULT NULL,
    import_time     DATETIME     DEFAULT NULL,
    create_by       BIGINT       DEFAULT NULL,
    update_by       BIGINT       DEFAULT NULL,
    update_time     DATETIME     DEFAULT NULL,
    deleted         TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_legacy_sched_id (legacy_id),
    KEY idx_wf_legacy_sched_status (status),
    KEY idx_wf_legacy_sched_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧 CMPP 定时调度任务归档(cmpp_task)';

-- 4) 旧后台异步任务归档(cmpp_systask; 如建索引/数据处理任务执行历史)
CREATE TABLE IF NOT EXISTS wf_legacy_system_task (
    id            BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    legacy_id     INT          NOT NULL COMMENT '旧 cmpp_systask.id',
    task_name     VARCHAR(255) DEFAULT NULL,
    data          TEXT         DEFAULT NULL COMMENT '任务参数 JSON',
    action        INT          DEFAULT NULL COMMENT '动作类型',
    status        INT          DEFAULT NULL COMMENT '状态: 0失败 1成功 等',
    remark        TEXT         DEFAULT NULL COMMENT '备注/结果',
    create_time   DATETIME     DEFAULT NULL,
    start_time    DATETIME     DEFAULT NULL,
    end_time      DATETIME     DEFAULT NULL,
    creator       VARCHAR(150) DEFAULT NULL,
    form_id       INT          DEFAULT NULL,
    import_time   DATETIME     DEFAULT NULL,
    create_by     BIGINT       DEFAULT NULL,
    update_by     BIGINT       DEFAULT NULL,
    update_time   DATETIME     DEFAULT NULL,
    deleted       TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_legacy_sys_id (legacy_id),
    KEY idx_wf_legacy_sys_status (status),
    KEY idx_wf_legacy_sys_form (form_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧 CMPP 后台异步任务归档(cmpp_systask)';

-- 5) 通用 JSON 归档(活动定义/插件定义/插件状态/流程上下文; 一张表覆盖, 不丢历史)
CREATE TABLE IF NOT EXISTS wf_legacy_archive (
    id           BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    legacy_table VARCHAR(64)  NOT NULL COMMENT '来源旧表名(cmpp_wf_activity_def 等)',
    legacy_id    VARCHAR(64)  NOT NULL COMMENT '旧表主键(字符串)',
    payload_json LONGTEXT     DEFAULT NULL COMMENT '整行原始 JSON',
    import_time  DATETIME     DEFAULT NULL,
    create_by    BIGINT       DEFAULT NULL,
    update_by    BIGINT       DEFAULT NULL,
    update_time  DATETIME     DEFAULT NULL,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_legacy_arc (legacy_table, legacy_id),
    KEY idx_wf_legacy_arc_table (legacy_table)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧工作流附属表通用 JSON 归档';

-- 6) 工作流运行时事件日志(监听器回调/认领/转办/委派/会签/发起等)
CREATE TABLE IF NOT EXISTS wf_event_log (
    id                  BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    process_instance_id VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 流程实例ID',
    task_id             VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 任务ID',
    task_name           VARCHAR(200) DEFAULT NULL COMMENT '任务节点名',
    event_type          VARCHAR(40)  NOT NULL COMMENT '事件类型: START/TASK_CREATE/TASK_COMPLETE/CLAIM/UNCLAIM/TRANSFER/DELEGATE/RESOLVE/COUNTERSIGN/LISTENER',
    operator_id         VARCHAR(64)  DEFAULT NULL COMMENT '操作人ID',
    operator_name       VARCHAR(100) DEFAULT NULL COMMENT '操作人姓名',
    detail              VARCHAR(2000) DEFAULT NULL COMMENT '事件详情(JSON/文本)',
    create_time         DATETIME     DEFAULT NULL COMMENT '事件时间',
    PRIMARY KEY (id),
    KEY idx_wf_evt_inst (process_instance_id),
    KEY idx_wf_evt_task (task_id),
    KEY idx_wf_evt_type (event_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作流运行时事件日志';
