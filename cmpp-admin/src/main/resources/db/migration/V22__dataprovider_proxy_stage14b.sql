-- =====================================================================
-- CMPP 全新重构 · 阶段 14b 旧 DataProvider 通用数据查询兼容 + Proxy 安全重建
-- 开发者: licx 2026-12 全新重构
--
-- 【旧系统方法级核对】
--   1) DataProviderAction(/runtime/dataProvider.jhtml, struts noAuthorityStack = 完全匿名放行):
--      execute() 必需 nodeId/formId/fields; from=db 直接拼 select fields from frm_{formId}
--      where/order by/limit(仅弱防护拦 update/insert/delete 关键词); from=service 走 SearchPlugin.getDataByQ;
--      getDataById() 走 Form2Plugin.getData; 响应 {totalCount,data:[...]} / 单对象, 支持 callback JSONP + ext。
--      新系统无 frm_* 物理表(表单数据落 form_data.data_json), 统一安全映射到 form_data 白名单参数化查询,
--      保留 nodeId/formId/from/fields/where/q/sorts/start/limit/callback/ext 调用形态与 JSONP 响应结构。
--   2) ProxyAction(/runtime/proxy.jhtml, 旧系统无任何鉴权/白名单, 存在 SSRF):
--      execute() GET 透传除 url 外 query; sendGet() params JSON 转 query; sendPost() 表单 POST; image() 二进制透传。
--      新系统【安全重建, 默认关闭】: 节点级配置开关 + host 白名单 + 内网/环回/链路本地拦截 + 协议白名单 +
--      超时/体积/重定向限制 + 审计; 旧 jhtml 参数形态保持兼容, 但默认 enabled=0 需管理员显式开启。
--
-- 说明: 审计表只追加不逻辑删除; proxy_config 用普通索引(沿用 V21 逻辑删除后唯一约束冲突教训), 服务层校验节点内唯一。
-- =====================================================================

-- 1. 服务端代理配置(节点级; node_id=0 表示全局默认; 旧 ProxyAction 无配置表, 本阶段为商用安全增强)
CREATE TABLE IF NOT EXISTS `runtime_proxy_config` (
    `id`                  BIGINT       NOT NULL COMMENT '雪花主键',
    `node_id`             BIGINT       NOT NULL DEFAULT 0 COMMENT '所属节点 sys_node.id; 0=全局默认配置',
    `config_name`         VARCHAR(100) NOT NULL COMMENT '配置名称',
    `enabled`             TINYINT      NOT NULL DEFAULT 0 COMMENT '是否启用代理: 0 关闭(默认, 安全) 1 启用',
    `allowed_hosts`       TEXT         NULL COMMENT '允许的目标 host JSON 数组: 精确 a.com / 后缀 .a.com / 通配 *.a.com / 可带端口',
    `allowed_methods`     VARCHAR(200) NOT NULL DEFAULT 'GET,POST' COMMENT '允许的 HTTP 方法(逗号分隔)',
    `connect_timeout_ms`  INT          NOT NULL DEFAULT 5000 COMMENT '连接超时毫秒',
    `read_timeout_ms`     INT          NOT NULL DEFAULT 10000 COMMENT '读取超时毫秒',
    `max_bytes`           INT          NOT NULL DEFAULT 2097152 COMMENT '响应体最大字节(默认 2MB)',
    `follow_redirects`    TINYINT      NOT NULL DEFAULT 0 COMMENT '是否跟随重定向: 0 否(手动校验, 更安全) 1 是',
    `allow_private_network` TINYINT    NOT NULL DEFAULT 0 COMMENT '是否允许内网/环回目标(仅本地联调, 生产必须 0)',
    `allow_anonymous`     TINYINT      NOT NULL DEFAULT 0 COMMENT '旧 jhtml 入口是否允许匿名(默认 0 需登录; 旧系统本匿名, 此为收紧开关)',
    `remark`              VARCHAR(500) NULL COMMENT '备注',
    `create_by`           BIGINT       NULL COMMENT '创建人ID',
    `create_time`         DATETIME     NULL COMMENT '创建时间',
    `update_by`           BIGINT       NULL COMMENT '更新人ID',
    `update_time`         DATETIME     NULL COMMENT '更新时间',
    `deleted`             TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0 正常 1 删除',
    PRIMARY KEY (`id`),
    KEY `idx_rpc_node` (`node_id`),
    KEY `idx_rpc_enabled` (`enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='服务端代理安全配置(阶段14b, 旧 ProxyAction 无此表)';

-- 2. 代理调用审计(只追加)
CREATE TABLE IF NOT EXISTS `runtime_proxy_call_log` (
    `id`            BIGINT       NOT NULL COMMENT '雪花主键',
    `node_id`       BIGINT       NULL COMMENT '节点ID',
    `client_ip`     VARCHAR(64)  NULL COMMENT '调用方 IP',
    `method`        VARCHAR(10)  NULL COMMENT 'HTTP 方法',
    `target_url`    VARCHAR(1000) NULL COMMENT '目标 URL(脱敏前原始)',
    `host`          VARCHAR(200) NULL COMMENT '目标 host',
    `status_code`   INT          NULL COMMENT '目标响应状态码',
    `response_bytes` BIGINT      NULL COMMENT '响应字节数',
    `cost_ms`       BIGINT       NULL COMMENT '耗时毫秒',
    `result`        VARCHAR(16)  NOT NULL DEFAULT 'FAIL' COMMENT 'PASS 放行 / BLOCK 安全拦截 / FAIL 异常',
    `error_msg`     VARCHAR(1000) NULL COMMENT '拦截或异常原因',
    `create_time`   DATETIME     NULL COMMENT '调用时间',
    PRIMARY KEY (`id`),
    KEY `idx_rpcl_node_time` (`node_id`, `create_time`),
    KEY `idx_rpcl_result` (`result`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='服务端代理调用审计(阶段14b)';

-- 3. DataProvider 通用数据查询审计(只追加)
CREATE TABLE IF NOT EXISTS `data_provider_call_log` (
    `id`            BIGINT       NOT NULL COMMENT '雪花主键',
    `node_id`       BIGINT       NULL COMMENT '节点ID',
    `form_id`       BIGINT       NULL COMMENT '解析后的表单定义ID',
    `from_source`   VARCHAR(16)  NULL COMMENT '来源: db/service',
    `fields`        VARCHAR(1000) NULL COMMENT '请求字段(摘要)',
    `where_clause`  VARCHAR(2000) NULL COMMENT 'where 原始片段(摘要)',
    `q`             VARCHAR(500) NULL COMMENT '关键字 q',
    `start_offset`  INT          NULL COMMENT '起始偏移',
    `limit_size`    INT          NULL COMMENT '每页条数',
    `total_count`   BIGINT       NULL COMMENT '命中总数',
    `cost_ms`       BIGINT       NULL COMMENT '耗时毫秒',
    `client_ip`     VARCHAR(64)  NULL COMMENT '调用方 IP',
    `success`       TINYINT      NOT NULL DEFAULT 0 COMMENT '是否成功: 0 失败 1 成功',
    `error_msg`     VARCHAR(1000) NULL COMMENT '错误原因',
    `create_time`   DATETIME     NULL COMMENT '调用时间',
    PRIMARY KEY (`id`),
    KEY `idx_dpcl_node_time` (`node_id`, `create_time`),
    KEY `idx_dpcl_form` (`form_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='DataProvider 通用数据查询审计(阶段14b)';
