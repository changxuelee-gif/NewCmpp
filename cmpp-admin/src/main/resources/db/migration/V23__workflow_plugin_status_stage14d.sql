-- =====================================================================
-- 阶段14d 工作流插件运行时状态(对齐旧 cmpp_wf_plugin_status / PluginStatusInfo)
-- 开发者: licx 2026-12
-- 旧系统语义(方法级研读 cmpp_web):
--   com.ifeng.cmpp.workflow.model.PluginStatus
--     status byte: 1 运行中 / 2 异常 / 3 正常终止 / 4 挂起
--   com.ifeng.cmpp.workflow.mapper.PluginStatusMapper#getPluginStatus(instanceId)
--     返回 PluginStatusInfo(pluginStartDate/pluginEndDate/status/cfgCode)
--   SwitchConditionScriptPlugin 取 dataPool.__condition__(String) 选分支;
--   ConditionScriptPlugin 取 dataPool.flag(Boolean) 选分支;
--   异常时执行 process_exception 脚本并置 status=2, 可挂起(status=4)。
-- 新系统: Flowable 服务任务脚本插件 WfScriptPluginDelegate 执行时写入本表;
--         状态机与旧系统一致, 扩展节点/活动/脚本/返回值/错误/耗时字段。
-- 注意: Flowable ACT_* 表由 flowable.database-schema-update=true 自动维护, 本脚本不触碰。
-- =====================================================================

CREATE TABLE IF NOT EXISTS wf_plugin_status (
    id                  BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    process_instance_id VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 流程实例ID(旧 processContext.id)',
    process_def_id      VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 流程定义ID',
    business_key        VARCHAR(128) DEFAULT NULL COMMENT '业务键(如 form_data.id/content.id/articleId)',
    node_id             BIGINT       DEFAULT NULL COMMENT '所属节点ID(类租户隔离, 旧 nodeId)',
    activity_id         VARCHAR(64)  DEFAULT NULL COMMENT '插件所在 BPMN 活动ID(旧 activityName)',
    plugin_def_id       VARCHAR(128) DEFAULT NULL COMMENT '插件定义ID/编码(旧 pluginName/pluginDefId)',
    plugin_code         VARCHAR(64)  DEFAULT NULL COMMENT '插件类型: script-condition/script-switch/script-task',
    script_codes        VARCHAR(512) DEFAULT NULL COMMENT '执行的脚本编码/ID列表(旧 ids)',
    status              TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 1运行中 2异常 3正常终止 4挂起(对齐旧 PluginStatus)',
    result_value        VARCHAR(1024) DEFAULT NULL COMMENT '脚本条件返回值(CONDITION=true/false; SWITCH=分支key)',
    error_message       TEXT         DEFAULT NULL COMMENT '异常信息(旧 doExceptionAlarm 摘要)',
    cost_ms             BIGINT       DEFAULT NULL COMMENT '执行耗时毫秒',
    plugin_start_time   DATETIME     DEFAULT NULL COMMENT '插件开始时间(旧 pluginStartTime)',
    plugin_end_time     DATETIME     DEFAULT NULL COMMENT '插件结束时间(旧 pluginEndTime)',
    create_by           BIGINT       DEFAULT NULL COMMENT '创建人',
    create_time         DATETIME     DEFAULT NULL COMMENT '创建时间',
    update_by           BIGINT       DEFAULT NULL COMMENT '更新人',
    update_time         DATETIME     DEFAULT NULL COMMENT '更新时间',
    deleted             TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    KEY idx_wf_plugin_inst (process_instance_id),
    KEY idx_wf_plugin_node (node_id),
    KEY idx_wf_plugin_status (status),
    KEY idx_wf_plugin_start (plugin_start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作流插件运行时状态(阶段14d, 对齐旧 PluginStatus)';
