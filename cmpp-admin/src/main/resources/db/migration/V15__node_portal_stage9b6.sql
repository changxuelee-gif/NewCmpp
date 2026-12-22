-- =====================================================================
-- 阶段 9b-6 节点(频道)运行时门户配置
-- 旧系统对应:
--   action/RuntimeMgrAction.java  按 nodeId 读写 ScriptType.sysMenu(运行时菜单)
--                                 与 ScriptType.runtimeConfig(welcomeUrl/headInject/bodyInject/changelogInject)
--   webapp/runtime/index.ftl      运行时业务人员操作端(ExtJS 外壳 + 节点菜单)
-- 新系统设计:
--   node_portal_config  每个频道节点一行, 结构化存储运行时菜单与门户注入配置;
--                       设计时(AdminLayout)可编辑, 运行时门户(PortalLayout)登录读取。
-- 开发者: licx 2026-12 全新重构
-- =====================================================================

CREATE TABLE IF NOT EXISTS node_portal_config (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    node_id        BIGINT       NOT NULL COMMENT '所属频道节点ID(sys_node.id); 0=全局默认配置',
    node_code      VARCHAR(32)  NULL COMMENT '旧节点编码冗余(如 19001), 便于迁移核对',
    menu_json      LONGTEXT     NULL COMMENT '运行时菜单JSON(对齐旧 ScriptType.sysMenu)',
    welcome_url    VARCHAR(500) NULL COMMENT '运行时欢迎页URL(对齐 runtimeConfig.welcomeUrl)',
    head_inject    MEDIUMTEXT   NULL COMMENT '运行时头部注入HTML(对齐 headInject)',
    body_inject    MEDIUMTEXT   NULL COMMENT '运行时底部注入HTML(对齐 bodyInject)',
    changelog_json LONGTEXT     NULL COMMENT '更新日志JSON(对齐 changelogInject)',
    status         TINYINT      NOT NULL DEFAULT 0 COMMENT '状态: 0启用 1停用',
    remark         VARCHAR(255) NULL COMMENT '备注',
    create_by      BIGINT       NULL COMMENT '创建人ID',
    create_time    DATETIME     NULL COMMENT '创建时间',
    update_by      BIGINT       NULL COMMENT '更新人ID',
    update_time    DATETIME     NULL COMMENT '更新时间',
    deleted        TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    -- 普通索引而非唯一索引: 逻辑删除后同 node_id 可重建, 避免唯一索引不含 deleted 的重建冲突
    KEY idx_node_portal_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='节点运行时门户配置(旧 sysMenu/runtimeConfig)';
