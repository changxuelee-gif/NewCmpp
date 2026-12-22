-- =====================================================================
-- CMPP 阶段7 脚本引擎重建 + 旧脚本/插件迁移 (licx 2026-12)
-- 开发者: licx 2026-12 全新重构(脱离旧 com.ifeng.cmpp.script 缺失 jar)
-- 说明:
--   1) scr_script_def      脚本定义(JavaScript, 17 类用途对齐旧 ScriptType; 含版本/来源/旧ID)
--   2) scr_script_version  脚本版本快照(每次内容变更生成新版本, 支持回滚)
--   3) scr_script_exec_log 脚本调试/运行执行日志(参数/结果/stdout/耗时/异常)
--   4) scr_plugin_def      插件中心: 内置 Java 插件(builtin=1, 反射文档) + 旧 cmpp_wf_plugin_def(155 条)归档
-- 旧 cmpp_script(44 条) 仅含元数据(id/name/nodeid/creator/createdate/intro), 源码在旧库未以独立表存储,
--   阶段7 先归档元数据(source=legacy), 脚本源码以新引擎在线编辑/迁移为准(报告已诚实说明)。
-- 注意: 脚本引擎基于 Rhino, 沙箱由应用层 ClassShutter + 指令计数超时 + 独立 Scope 实现, 不触碰 Flowable ACT_* 表。
-- =====================================================================

-- 1) 脚本定义
CREATE TABLE IF NOT EXISTS scr_script_def (
    id              BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    script_code     VARCHAR(128) NOT NULL COMMENT '脚本编码(唯一, 如 common.openAuth)',
    script_name     VARCHAR(200) NOT NULL COMMENT '脚本名称',
    script_type     VARCHAR(32)  NOT NULL DEFAULT 'other' COMMENT '类型: common/form/list/interf/interf_template/subscribe/task/sysMenu/runtimeConfig/dynPage/dynPage_template/dynPagePlus/dynPagePlus_template/process/process_exception/other',
    category        VARCHAR(64)  DEFAULT NULL COMMENT '业务分类',
    description     VARCHAR(1000) DEFAULT NULL COMMENT '脚本说明',
    content         LONGTEXT     DEFAULT NULL COMMENT 'JavaScript 源码',
    status          TINYINT      NOT NULL DEFAULT 0 COMMENT '状态: 0停用 1启用',
    current_version INT          NOT NULL DEFAULT 0 COMMENT '当前版本号',
    source          VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT '来源: manual 新建 / legacy 旧系统迁移',
    legacy_id       INT          DEFAULT NULL COMMENT '旧 cmpp_script.id',
    node_id         INT          DEFAULT NULL COMMENT '旧所属节点 cmpp_node.id',
    creator         VARCHAR(64)  DEFAULT NULL COMMENT '旧创建人(迁移保留)',
    create_by       BIGINT       DEFAULT NULL,
    update_by       BIGINT       DEFAULT NULL,
    create_time     DATETIME     DEFAULT NULL,
    update_time     DATETIME     DEFAULT NULL,
    deleted         TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_scr_code (script_code),
    UNIQUE KEY uk_scr_legacy_id (legacy_id),
    KEY idx_scr_type (script_type),
    KEY idx_scr_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脚本定义(阶段7)';

-- 2) 脚本版本快照
CREATE TABLE IF NOT EXISTS scr_script_version (
    id           BIGINT      NOT NULL COMMENT '主键(雪花ID)',
    script_id    BIGINT      NOT NULL COMMENT '脚本定义ID',
    version_no   INT         NOT NULL COMMENT '版本号(从1递增)',
    content      LONGTEXT    DEFAULT NULL COMMENT '该版本源码快照',
    md5          VARCHAR(64) DEFAULT NULL COMMENT '源码 MD5',
    change_note  VARCHAR(500) DEFAULT NULL COMMENT '变更说明',
    create_by    BIGINT      DEFAULT NULL,
    create_time  DATETIME    DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_scr_ver (script_id, version_no),
    KEY idx_scr_ver_script (script_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脚本版本快照(阶段7)';

-- 3) 脚本执行日志(调试/运行)
CREATE TABLE IF NOT EXISTS scr_script_exec_log (
    id             BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    script_id      BIGINT       DEFAULT NULL COMMENT '脚本定义ID(临时脚本可为空)',
    script_code    VARCHAR(128) DEFAULT NULL COMMENT '脚本编码',
    version_no     INT          DEFAULT NULL COMMENT '执行时版本号',
    trigger_type   VARCHAR(16)  NOT NULL DEFAULT 'DEBUG' COMMENT '触发方式: DEBUG 调试 / RUN 正式运行',
    operator_id    BIGINT       DEFAULT NULL,
    operator_name  VARCHAR(64)  DEFAULT NULL,
    params_json    MEDIUMTEXT   DEFAULT NULL COMMENT '入参 JSON',
    result_text    MEDIUMTEXT   DEFAULT NULL COMMENT '返回值文本',
    stdout_text    MEDIUMTEXT   DEFAULT NULL COMMENT 'console/out 输出收集',
    status         VARCHAR(16)  NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS / FAIL / TIMEOUT',
    error_message  TEXT         DEFAULT NULL COMMENT '异常信息',
    cost_ms        BIGINT       DEFAULT NULL COMMENT '耗时毫秒',
    create_time    DATETIME     DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_scr_exec_script (script_id),
    KEY idx_scr_exec_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脚本执行日志(阶段7)';

-- 4) 插件定义/归档(内置 Java 插件 + 旧工作流插件配置)
CREATE TABLE IF NOT EXISTS scr_plugin_def (
    id              BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    plugin_code     VARCHAR(128)  NOT NULL COMMENT '插件编码(JS 全局名, 如 log/string; 旧归档为 wfplugin_<legacyId>)',
    plugin_name     VARCHAR(200)  DEFAULT NULL COMMENT '插件名称',
    category        VARCHAR(64)   DEFAULT NULL COMMENT '分类(对齐旧 @PluginClass.tag)',
    scope           VARCHAR(255)  DEFAULT NULL COMMENT '适用范围(逗号分隔, 对齐旧 @PluginClass.scope)',
    description     VARCHAR(1000) DEFAULT NULL COMMENT '插件说明',
    methods_json    MEDIUMTEXT    DEFAULT NULL COMMENT '方法文档 JSON(反射生成: 名称/参数/返回/说明)',
    builtin         TINYINT       NOT NULL DEFAULT 0 COMMENT '1 内置 Java 插件 / 0 旧工作流插件配置归档',
    enabled         TINYINT       NOT NULL DEFAULT 1 COMMENT '是否启用',
    -- 旧 cmpp_wf_plugin_def 归档字段
    legacy_id       INT           DEFAULT NULL COMMENT '旧 cmpp_wf_plugin_def.id',
    plugin_type     INT           DEFAULT NULL COMMENT '旧插件类型: 0 动作 / 2 条件',
    node_id         INT           DEFAULT NULL COMMENT '旧节点ID',
    activity_id     INT           DEFAULT NULL COMMENT '旧活动/节点定义ID',
    mail_to         VARCHAR(1000) DEFAULT NULL COMMENT '邮件收件人',
    rtx_to          VARCHAR(1000) DEFAULT NULL COMMENT 'RTX 收件人',
    sms_to          VARCHAR(1000) DEFAULT NULL COMMENT '短信收件人',
    script_type     VARCHAR(32)   DEFAULT NULL COMMENT '脚本类型',
    stop_on_exception VARCHAR(4)  DEFAULT NULL COMMENT '异常是否中断 Y/N',
    execute_case    VARCHAR(255)  DEFAULT NULL COMMENT '执行条件',
    cfg_code        VARCHAR(255)  DEFAULT NULL COMMENT '画布配置引用(如 ccCell#2)',
    raw_json        LONGTEXT      DEFAULT NULL COMMENT '旧记录原始 JSON',
    import_time     DATETIME      DEFAULT NULL COMMENT '导入时间',
    create_by       BIGINT        DEFAULT NULL,
    update_by       BIGINT        DEFAULT NULL,
    create_time     DATETIME      DEFAULT NULL,
    update_time     DATETIME      DEFAULT NULL,
    deleted         TINYINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_scr_plugin_code (plugin_code),
    UNIQUE KEY uk_scr_plugin_legacy (legacy_id),
    KEY idx_scr_plugin_builtin (builtin),
    KEY idx_scr_plugin_type (plugin_type),
    KEY idx_scr_plugin_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脚本插件中心/旧工作流插件归档(阶段7)';
