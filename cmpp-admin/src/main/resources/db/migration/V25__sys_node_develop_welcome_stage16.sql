-- =============================================================================
-- 阶段16 根节点管理页功能对齐老系统 index.ftl
-- 开发者: licx 2026-12
-- 背景:
--   老系统根页(index.ftl)每张节点卡片提供「设计时配置」弹窗(developMenuConfig),
--   仅维护一个 welcomeUrl, 后端 develop/developMgr!readDevelopConfig/writeDevelopConfig
--   以 ScriptType.developConfig(bizId=nodeId) 持久化; 设计时外壳 develop/index.ftl
--   第199/461行读取 welcomeUrl 作为设计时工作台默认 iframe 欢迎页(缺省回退内置页)。
-- 重构实现层简化(语义保真):
--   新系统将该节点级属性直接落在 sys_node 表(与 domain/env/remark 等同级),
--   不再单独建脚本配置表; SysNodeController 的 create/update 经 @RequestBody 自动透传。
--   运行时门户配置(menuJson/headInject/bodyInject/changelogJson/welcomeUrl)仍在
--   node_portal_config 表, 与本列(设计时)职责分离, 勿混淆。
-- 幂等: MySQL 8.0 不支持 ADD COLUMN IF NOT EXISTS(8.0.29 前), 用 information_schema 判断。
-- =============================================================================

SET @db := DATABASE();
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'sys_node' AND COLUMN_NAME = 'develop_welcome_url'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sys_node ADD COLUMN develop_welcome_url VARCHAR(500) NULL COMMENT ''设计时欢迎页URL(对齐旧 developMgr developConfig.welcomeUrl; 设计时外壳默认iframe)'' AFTER remark',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
