-- =====================================================================
-- 阶段 9b-6b-2c: 旧 cmpp_user 主数据迁移 -> sys_user
-- 开发者: licx 2026-12 全新重构
-- 说明:
--   1. 旧 cmpp_user.id 为 int 自增主键, 新 sys_user.id 为雪花 bigint,
--      不直接复用旧主键(避免与 MyBatis-Plus ASSIGN_ID 冲突), 新增 legacy_id 溯源列。
--   2. 逻辑删除表的唯一索引不含 deleted 列会在重建/重复导入时触发 Duplicate,
--      故沿用 V10~V16 惯例使用普通索引; 导入幂等由服务层按 legacy_id + username 双保险保证。
--   3. 旧密码为 32 位大写 MD5 截取前 16 位(见 cmpp_web AuthorityAction 第 442 行),
--      原样存入 sys_user.password(varchar(128) 足够), 登录时兼容校验并在成功后升级 BCrypt。
-- =====================================================================

ALTER TABLE `sys_user`
    ADD COLUMN `legacy_id` bigint DEFAULT NULL COMMENT '旧 cmpp_user.id(阶段9b-6b-2c 迁移溯源; 种子/admin 为 NULL)' AFTER `id`;

CREATE INDEX `idx_sys_user_legacy_id` ON `sys_user` (`legacy_id`);
