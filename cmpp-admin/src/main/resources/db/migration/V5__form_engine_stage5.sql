-- =====================================================================
-- CMPP 全新重构平台 V5 阶段5: 表单引擎完整化 + frm_* 历史数据迁移
-- 开发者: licx 2026-12
-- 说明:
--   1) form_def 增加 storage_mode(JSON 通用表 / PHYSICAL 物理表双轨) 与 source(manual/legacy);
--   2) form_data 增加 batch_id, 承载 frm_* 历史数据迁移批次, 支持按批次回滚;
--   3) 列表视图配置(listConfig)以 JSON 存于 form_def.config_json, 无需额外列。
-- 幂等: Flyway 每个版本仅执行一次。
-- =====================================================================
SET NAMES utf8mb4;

-- ---------- 表单定义: 存储模式 + 来源 ----------
ALTER TABLE form_def
    ADD COLUMN storage_mode VARCHAR(16) NOT NULL DEFAULT 'JSON' COMMENT '存储模式 JSON通用JSON表(默认) / PHYSICAL动态物理表(路线B)' AFTER table_name,
    ADD COLUMN source       VARCHAR(32) NOT NULL DEFAULT 'manual' COMMENT '来源 manual手工创建 / legacy旧库cmpp_formconfig迁移' AFTER storage_mode;

-- ---------- 表单数据: 迁移批次(回滚用) ----------
ALTER TABLE form_data
    ADD COLUMN batch_id VARCHAR(64) DEFAULT NULL COMMENT '历史数据迁移批次ID(按批次回滚)' AFTER biz_key,
    ADD KEY idx_fd_batch (batch_id);
