-- =====================================================================
-- CMPP 全新重构 · 阶段 9b-3 开放接口模块
-- 开发者: licx 2026-12 全新重构
-- 对齐旧库 fmdb.cmpp_interface(1010 行, 元数据; 脚本/模板正文由旧 ScriptService 存储, 不在该表)
-- 新增: open_interface(接口定义) + open_api_call_log(调用审计, 旧库无独立表, 商用增强)
-- 说明: old_id 用普通索引(非唯一), 规避逻辑删除后同 old_id 重建的唯一约束冲突(沿用 V10/V11/V12 教训)
-- =====================================================================

-- 1. 开放接口定义表(对齐旧 cmpp_interface: name/nodeid/creator/createdate/params/description/reqlogin)
CREATE TABLE IF NOT EXISTS `open_interface` (
    `id`               BIGINT       NOT NULL COMMENT '雪花主键',
    `old_id`           BIGINT       NULL COMMENT '旧 cmpp_interface.id(迁移幂等键)',
    `node_id`          BIGINT       NULL COMMENT '所属节点 sys_node.id(新雪花)',
    `old_node_id`      INT          NULL COMMENT '旧 nodeid 冗余(如 19001)',
    `name`             VARCHAR(100) NOT NULL COMMENT '接口名称(旧 name varchar50, 放宽到100)',
    `creator`          VARCHAR(64)  NULL COMMENT '创建人(旧 creator 文本)',
    `params_json`      TEXT         NULL COMMENT '参数描述 JSON 数组(旧 params, 元素 param1_name/type/desc)',
    `description`      TEXT         NULL COMMENT '接口说明(旧 description)',
    `req_login`        TINYINT      NOT NULL DEFAULT 0 COMMENT '是否需要登录: 0 匿名可调用 1 需 Sa-Token 登录(对齐旧 reqlogin)',
    `status`           TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 0 停用 1 启用(旧表无, 商用增强)',
    `script_content`   MEDIUMTEXT   NULL COMMENT '接口脚本源码(JS/Rhino 沙箱; 旧 ScriptService interf 类型, 迁移时正文缺失可后台补录)',
    `template_content` MEDIUMTEXT   NULL COMMENT '输出模板(FreeMarker; 旧 ScriptService interf_template 类型)',
    `source`           VARCHAR(16)  NOT NULL DEFAULT 'legacy' COMMENT '来源: legacy 旧库迁移 / manual 后台新建',
    `create_by`        BIGINT       NULL COMMENT '创建人ID',
    `create_time`      DATETIME     NULL COMMENT '创建时间(迁移保留旧 createdate 秒级时间戳转换值)',
    `update_by`        BIGINT       NULL COMMENT '更新人ID',
    `update_time`      DATETIME     NULL COMMENT '更新时间',
    `deleted`          TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0 正常 1 删除',
    PRIMARY KEY (`id`),
    KEY `idx_oi_old` (`old_id`),
    KEY `idx_oi_node` (`node_id`),
    KEY `idx_oi_req` (`req_login`),
    KEY `idx_oi_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='开放接口定义(阶段9b-3, 对齐旧 cmpp_interface)';

-- 2. 开放接口调用审计日志(旧库无独立调用日志表; 旧"查看日志"走脚本执行日志, 新系统由 scr_script_exec_log 承接)
CREATE TABLE IF NOT EXISTS `open_api_call_log` (
    `id`                BIGINT       NOT NULL COMMENT '雪花主键',
    `interface_id`      BIGINT       NULL COMMENT '调用的 open_interface.id',
    `old_interface_id`  BIGINT       NULL COMMENT '旧接口ID(溯源)',
    `node_id`           BIGINT       NULL COMMENT '节点ID',
    `caller_ip`         VARCHAR(64)  NULL COMMENT '调用方 IP',
    `user_agent`        VARCHAR(500) NULL COMMENT 'User-Agent',
    `request_method`    VARCHAR(10)  NULL COMMENT 'HTTP 方法',
    `request_uri`       VARCHAR(500) NULL COMMENT '请求 URI',
    `request_params`    MEDIUMTEXT   NULL COMMENT '请求参数/Body 摘要(截断)',
    `response_status`   INT          NULL COMMENT 'HTTP 响应状态码',
    `cost_ms`           BIGINT       NULL COMMENT '耗时毫秒',
    `status`            VARCHAR(16)  NULL COMMENT 'SUCCESS / FAIL',
    `error_message`     TEXT         NULL COMMENT '失败原因',
    `caller_user_id`    BIGINT       NULL COMMENT '登录调用方用户ID(req_login=1)',
    `caller_name`       VARCHAR(64)  NULL COMMENT '登录调用方名称',
    `create_time`       DATETIME     NULL COMMENT '调用时间',
    PRIMARY KEY (`id`),
    KEY `idx_oacl_if` (`interface_id`),
    KEY `idx_oacl_time` (`create_time`),
    KEY `idx_oacl_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='开放接口调用审计日志(阶段9b-3 商用增强)';
