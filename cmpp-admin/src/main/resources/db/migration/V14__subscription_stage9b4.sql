-- =====================================================================
-- 阶段 9b-4 数据订阅子域全量平移
-- 旧库(只读 RDS fmdb):
--   cmpp_source            数据源(旧 0 行): id/name/formId/fieldList/nodeid/des
--   cmpp_source_subscribe  订阅(旧 0 行): id/name/sourceId/callBackUrl/method/
--                                          fieldList/subscribeDate(秒)/lastPushDate(秒)/status/creator
-- 旧代码:
--   action/source/SourceAction.java        数据源+订阅管理端
--   source/SubscribeService.java           表单提交后入口
--   source/SubscribeHandler.java           脚本过滤 + HTTP 推送 + 状态机 + 内存统计
--   source/SubscribeDataReplay.java        按 id 区间历史数据回放
-- 新库设计:
--   sub_source        数据源(雪花主键 + old_id 幂等迁移)
--   sub_subscription  订阅(状态枚举对齐旧 0正常/1待审核/2停止/3脚本错误/4推送错误/5错误中止)
--   sub_push_log      推送审计(替代旧 OSCache 内存统计, 重启不丢, 可分页追溯)
-- 开发者: licx 2026-12 全新重构
-- =====================================================================

-- 1. 数据源(对应旧 cmpp_source)
CREATE TABLE IF NOT EXISTS sub_source (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    old_id        INT          NULL COMMENT '旧库 cmpp_source.id(迁移幂等键)',
    node_id       BIGINT       NULL COMMENT '新频道节点ID(sys_node)',
    old_node_id   INT          NULL COMMENT '旧节点ID(nodeid)',
    name          VARCHAR(100) NOT NULL COMMENT '数据源名称',
    form_id       BIGINT       NULL COMMENT '绑定表单定义ID(form_def.id)',
    old_form_id   INT          NULL COMMENT '旧表单ID(cmpp_formconfig.id)',
    field_list    TEXT         NULL COMMENT '推送字段清单JSON: [{field,type,title}]',
    description   VARCHAR(500) NULL COMMENT '数据源描述(旧 des)',
    source        VARCHAR(20)  NOT NULL DEFAULT 'manual' COMMENT '来源: manual 手工 / legacy 旧库迁移',
    create_by     BIGINT       NULL COMMENT '创建人ID',
    create_time   DATETIME     NULL COMMENT '创建时间',
    update_by     BIGINT       NULL COMMENT '更新人ID',
    update_time   DATETIME     NULL COMMENT '更新时间',
    deleted       TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    KEY idx_sub_source_old (old_id),
    KEY idx_sub_source_node (node_id),
    KEY idx_sub_source_form (form_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据订阅-数据源(旧 cmpp_source)';

-- 2. 订阅(对应旧 cmpp_source_subscribe)
CREATE TABLE IF NOT EXISTS sub_subscription (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    old_id          INT          NULL COMMENT '旧库 cmpp_source_subscribe.id(迁移幂等键)',
    source_id       BIGINT       NOT NULL COMMENT '所属数据源ID(sub_source.id)',
    old_source_id   INT          NULL COMMENT '旧数据源ID',
    name            VARCHAR(100) NOT NULL COMMENT '订阅名称',
    call_back_url   VARCHAR(500) NULL COMMENT '回调地址(http/https; dyn:// 动态前端阶段10接入)',
    method          VARCHAR(10)  NOT NULL DEFAULT 'post' COMMENT '回调方法: get/post',
    field_list      TEXT         NULL COMMENT '推送字段JSON数组(脚本未返回字段时兜底)',
    subscribe_date  DATETIME     NULL COMMENT '订阅时间(旧 subscribeDate 秒级转换)',
    last_push_date  DATETIME     NULL COMMENT '最后成功推送时间(旧 lastPushDate)',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 0正常 1待审核 2停止 3脚本错误 4推送错误 5错误中止',
    creator         VARCHAR(100) NULL COMMENT '创建人名称(旧 creator)',
    script_content  MEDIUMTEXT   NULL COMMENT '订阅过滤脚本(Rhino JS, 返回 {push,fields})',
    dyn_ids         VARCHAR(500) NULL COMMENT '动态前端ID逗号分隔(旧 dynIds, 阶段10 DynamicConfig 接入)',
    retry_count     INT          NOT NULL DEFAULT 3 COMMENT '推送失败重试次数(旧 cmpp.subscribe.retry.count)',
    source          VARCHAR(20)  NOT NULL DEFAULT 'manual' COMMENT '来源: manual/legacy',
    create_by       BIGINT       NULL,
    create_time     DATETIME     NULL,
    update_by       BIGINT       NULL,
    update_time     DATETIME     NULL,
    deleted         TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_sub_sub_old (old_id),
    KEY idx_sub_sub_source (source_id),
    KEY idx_sub_sub_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据订阅-订阅(旧 cmpp_source_subscribe)';

-- 3. 推送审计日志(替代旧 SourceSubscribeInfo 的 OSCache 内存计数, 持久化可追溯)
CREATE TABLE IF NOT EXISTS sub_push_log (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    subscription_id BIGINT       NULL COMMENT '订阅ID(sub_subscription.id)',
    source_id       BIGINT       NULL COMMENT '数据源ID',
    form_id         BIGINT       NULL COMMENT '表单定义ID',
    record_id       VARCHAR(64)  NULL COMMENT '表单数据主键(form_data.id / bizKey)',
    trigger_type    VARCHAR(16)  NOT NULL DEFAULT 'MANUAL' COMMENT '触发方式: AUTO 表单提交 / MANUAL 手动测试 / REPLAY 数据回放 / TEST 调试',
    request_url     VARCHAR(500) NULL COMMENT '实际请求URL',
    request_method  VARCHAR(10)  NULL COMMENT '请求方法',
    request_params  MEDIUMTEXT   NULL COMMENT '请求参数(JSON)',
    response_status INT          NULL COMMENT 'HTTP响应状态码',
    response_body   MEDIUMTEXT   NULL COMMENT '响应体(截断)',
    cost_ms         BIGINT       NULL COMMENT '耗时毫秒',
    status          VARCHAR(16)  NOT NULL COMMENT '结果: SUCCESS 成功 / FAIL 推送失败 / SCRIPT_ERROR 脚本失败',
    error_message   VARCHAR(2000) NULL COMMENT '错误信息',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '推送时间',
    PRIMARY KEY (id),
    KEY idx_sub_log_sub (subscription_id),
    KEY idx_sub_log_source (source_id),
    KEY idx_sub_log_status (status),
    KEY idx_sub_log_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据订阅-推送审计日志';
