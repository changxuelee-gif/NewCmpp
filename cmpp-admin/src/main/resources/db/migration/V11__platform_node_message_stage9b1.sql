-- =====================================================================
-- CMPP 阶段9b-1: 节点环境增强(旧 cmpp_node 七段 JSON) + 站内消息(旧 cmpp_message)
-- 开发者: licx 2026-12 全新重构(脱离旧 com.ifeng 代码)
-- 说明:
--   1) sys_node 扩展旧 cmpp_node 的部署/环境 JSON 列与 old_id 映射;
--      旧 cmpp_node.id 是业务节点编码(19001 等), 被 cmpp_interface / cmpp_message /
--      cmpp_resource_file(folder).nodeid 引用, 故与阶段4 的"频道节点"同源, 直接扩展而非另建表。
--   2) 新建 platform_message 承接旧 cmpp_message(旧 createdate/enddate 为秒级 int, 迁移转 datetime)。
-- 幂等: Flyway 仅执行一次; 数据行幂等由迁移器按 old_id / legacy_id 保证。
-- =====================================================================

-- 1. sys_node 扩展(旧 cmpp_node 七段 JSON + 旧主键映射)
ALTER TABLE sys_node
    ADD COLUMN old_id BIGINT NULL COMMENT '旧 cmpp_node.id(业务节点编码, 如 19001)' AFTER node_code,
    ADD COLUMN remote_json TEXT NULL COMMENT '旧 remote 远程主机JSON {ip,port,uname,pwd,remoteDeployPath,remoteDataPath}',
    ADD COLUMN master_db_json TEXT NULL COMMENT '旧 masterdb 主库JSON {ip,port,uname,pwd,dbname,writable,readable}',
    ADD COLUMN slave_db_json TEXT NULL COMMENT '旧 slavedb 从库JSON {ip,port,uname,pwd,dbname,writable,readable}',
    ADD COLUMN public_search_json TEXT NULL COMMENT '旧 publicsearch 公网搜索主机JSON数组 [{ip,port}]',
    ADD COLUMN private_search_json TEXT NULL COMMENT '旧 privatesearch 内网搜索主机JSON数组 [{ip,port}]',
    ADD COLUMN nosql_json TEXT NULL COMMENT '旧 nosql NoSQL主机JSON {ip,port}',
    ADD COLUMN env_json TEXT NULL COMMENT '旧 env 节点环境键值JSON数组 [{key,value,desc}]';

-- 普通索引(非唯一): 逻辑删除表的唯一索引若不含 deleted 会导致删除后同编码无法重建(V10 教训),
-- 业务唯一性改在 Service/迁移器未删除范围校验。
CREATE INDEX idx_sys_node_old_id ON sys_node (old_id);

-- 2. 站内消息 / 公告 platform_message
CREATE TABLE IF NOT EXISTS platform_message (
    id BIGINT NOT NULL COMMENT '雪花主键',
    title VARCHAR(100) NOT NULL COMMENT '消息标题',
    content MEDIUMTEXT NULL COMMENT '消息正文',
    node_id BIGINT NULL COMMENT '关联 sys_node.id(新主键); NULL=全局消息',
    old_node_id BIGINT NULL COMMENT '旧 cmpp_node.id(19001 等)',
    node_name VARCHAR(128) NULL COMMENT '节点名称冗余',
    creator VARCHAR(64) NULL COMMENT '创建人(登录主体; 迁移数据保留旧 creator 文本)',
    expire_time DATETIME NULL COMMENT '过期时间(旧 enddate 秒级时间戳转换); NULL=永久',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '状态 0有效 1手动失效',
    source VARCHAR(16) NOT NULL DEFAULT 'manual' COMMENT '来源 manual/legacy',
    legacy_id BIGINT NULL COMMENT '旧 cmpp_message.id',
    create_by BIGINT NULL COMMENT '创建人ID',
    create_time DATETIME NULL COMMENT '创建时间',
    update_by BIGINT NULL COMMENT '更新人ID',
    update_time DATETIME NULL COMMENT '更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 0否 1是',
    PRIMARY KEY (id),
    KEY idx_pm_node (node_id),
    KEY idx_pm_expire (expire_time),
    KEY idx_pm_legacy (legacy_id),
    KEY idx_pm_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='平台站内消息/公告(阶段9b-1)';
