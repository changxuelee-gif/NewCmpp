-- =====================================================================
-- 阶段 13a 用户组权限路径规则(保真旧 cmpp_authority)
-- 旧系统对应:
--   cmpp_authority(id, type, permission, powerpath, groupid, permissionString)
--     type=0 排除(拒绝优先) / type=1 授权(允许)
--     permission 位掩码: 1查看 2添加 4修改 8删除 16发布
--     powerpath 为正则表达式, SecurityManager 用 Pattern.matches 全匹配;
--     判定顺序: 先 type=0 拒绝命中即拒, 再 type=1 允许命中即放, 均未命中默认拒绝
--     (空路径默认放行)。用户经 cmpp_user_group 多组聚合。
-- 新系统设计:
--   sys_group_authority 原样保真旧路径规则(数据级权威, 可迁移/可双跑校验);
--   与 sys_role/sys_menu RBAC(功能级 @SaCheckPermission) 并存:
--   RBAC 管"能不能进这个功能/接口", 本表管"该用户组对某条业务路径/数据的操作位",
--   由 LegacyAuthorityEvaluator 复刻旧 SecurityManager 语义供双跑比对, 默认不拦截主链路。
-- 开发者: licx 2026-12 全新重构
-- =====================================================================

CREATE TABLE IF NOT EXISTS sys_group_authority (
    id                BIGINT       NOT NULL COMMENT '雪花主键',
    group_id          BIGINT       NOT NULL COMMENT '用户组ID(sys_user_group.id)',
    legacy_group_id   INT          NULL COMMENT '旧 cmpp_group.id(迁移溯源, 便于核对)',
    legacy_id         INT          NULL COMMENT '旧 cmpp_authority.id(迁移幂等键)',
    auth_type         TINYINT      NOT NULL DEFAULT 1 COMMENT '类型: 0排除(拒绝优先) 1授权(允许)',
    permission        INT          NOT NULL DEFAULT 0 COMMENT '操作位掩码: 1查看 2添加 4修改 8删除 16发布',
    permission_string VARCHAR(128) NULL COMMENT '权限项中文描述(查看,添加,修改,删除,发布)',
    powerpath         VARCHAR(1024) NOT NULL COMMENT '权限校验正则(旧 powerpath, Java matches 全匹配)',
    source            VARCHAR(32)  NOT NULL DEFAULT 'legacy' COMMENT '来源: legacy旧库迁移 manual新系统手工',
    batch_id          VARCHAR(64)  NULL COMMENT '迁移批次号(一次导入一个批次)',
    create_by         BIGINT       NULL COMMENT '创建人ID',
    create_time       DATETIME     NULL COMMENT '创建时间',
    update_by         BIGINT       NULL COMMENT '更新人ID',
    update_time       DATETIME     NULL COMMENT '更新时间',
    deleted           TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    -- 普通索引而非唯一索引: 逻辑删除后同 legacy_id 可重建, 避免唯一索引不含 deleted 的重建冲突
    KEY idx_sga_group (group_id),
    KEY idx_sga_legacy (legacy_id),
    KEY idx_sga_legacy_group (legacy_group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户组权限路径规则(保真旧 cmpp_authority)';
