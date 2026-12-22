-- =====================================================================
-- 阶段 9b-6b 用户组(对齐旧 cmpp_group / cmpp_user_group) + 用户节点授权(安全增强层)
-- 旧系统对应:
--   cmpp_group        用户组(7 行: 开发人员/系统管理员/运营人员...)
--   cmpp_user_group   用户-用户组多对多(51 行)
--   cmpp_authority    权限绑定 groupid + powerpath 正则 + 位掩码(15 行)
-- 旧系统无独立"用户-节点授权"表: 用户与节点解耦, 业务 nodeId 显式传参, 运行时登录即可。
-- 新系统设计:
--   sys_user_group          用户组(组织/业务分组, 权限仍走 sys_role/sys_menu RBAC)
--   sys_user_group_member   用户-用户组关联(对齐 cmpp_user_group)
--   sys_user_node           用户-节点授权(在旧宽松语义上的安全增强: admin 全节点;
--                           普通用户有授权记录则严格按记录, 无记录宽松回退 sys_user.node_id 默认节点)
-- 开发者: licx 2026-12 全新重构
-- =====================================================================

CREATE TABLE IF NOT EXISTS sys_user_group (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    old_id       BIGINT       NULL COMMENT '旧 cmpp_group.id(迁移幂等匹配)',
    group_code   VARCHAR(64)  NULL COMMENT '组编码(如 dev/admin/ops)',
    group_name   VARCHAR(64)  NOT NULL COMMENT '组名称(对齐旧 groupName)',
    remark       VARCHAR(255) NULL COMMENT '备注',
    status       TINYINT      NOT NULL DEFAULT 0 COMMENT '状态: 0启用 1停用',
    create_by    BIGINT       NULL COMMENT '创建人ID',
    create_time  DATETIME     NULL COMMENT '创建时间',
    update_by    BIGINT       NULL COMMENT '更新人ID',
    update_time  DATETIME     NULL COMMENT '更新时间',
    deleted      TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    -- 普通索引而非唯一索引: 逻辑删除后同 old_id/group_code 可重建, 避免唯一索引不含 deleted 的重建冲突
    KEY idx_user_group_old (old_id),
    KEY idx_user_group_code (group_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户组(对齐旧 cmpp_group)';

CREATE TABLE IF NOT EXISTS sys_user_group_member (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    group_id     BIGINT       NOT NULL COMMENT '用户组ID(sys_user_group.id)',
    user_id      BIGINT       NOT NULL COMMENT '用户ID(sys_user.id)',
    create_by    BIGINT       NULL COMMENT '创建人ID',
    create_time  DATETIME     NULL COMMENT '创建时间',
    update_by    BIGINT       NULL COMMENT '更新人ID',
    update_time  DATETIME     NULL COMMENT '更新时间',
    deleted      TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    KEY idx_ugm_group (group_id),
    KEY idx_ugm_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户组-成员关联(对齐旧 cmpp_user_group)';

CREATE TABLE IF NOT EXISTS sys_user_node (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    user_id      BIGINT       NOT NULL COMMENT '用户ID(sys_user.id)',
    node_id      BIGINT       NOT NULL COMMENT '授权节点ID(sys_node.id 雪花)',
    node_code    VARCHAR(32)  NULL COMMENT '节点旧编码冗余(如 19001), 便于迁移核对',
    auth_type    TINYINT      NOT NULL DEFAULT 1 COMMENT '授权类型: 1可访问 2可管理(预留)',
    remark       VARCHAR(255) NULL COMMENT '备注',
    create_by    BIGINT       NULL COMMENT '创建人ID',
    create_time  DATETIME     NULL COMMENT '创建时间',
    update_by    BIGINT       NULL COMMENT '更新人ID',
    update_time  DATETIME     NULL COMMENT '更新时间',
    deleted      TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    KEY idx_un_user (user_id),
    KEY idx_un_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-节点授权(旧系统无此表, 新系统安全增强层)';
