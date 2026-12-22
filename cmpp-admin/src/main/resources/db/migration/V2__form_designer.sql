-- =====================================================================
-- CMPP 全新重构平台 V2 阶段2: 可视化表单设计器 / 版本快照 / 数据检索
-- 开发者: licx 2026-12
-- 说明:
--   1) form_def_version 保存每次"发布"的设计器 JSON 快照(方案 4.1 form_def_version);
--   2) form_data 增加 search_text 冗余检索文本, 供列表关键字搜索(复杂全文检索阶段3走 ES)。
-- 幂等: Flyway 每个版本仅执行一次, 无需 IF NOT EXISTS 包裹 ALTER。
-- =====================================================================
SET NAMES utf8mb4;

-- ---------- 表单定义版本快照(每次发布一条) ----------
CREATE TABLE IF NOT EXISTS form_def_version (
    id           BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    form_id      BIGINT       NOT NULL COMMENT '表单定义ID',
    version      INT          NOT NULL COMMENT '发布版本号',
    config_json  LONGTEXT     COMMENT '该版本设计器JSON快照(字段/布局/校验)',
    publish_by   VARCHAR(64)  DEFAULT NULL COMMENT '发布人(登录账号或用户ID)',
    publish_time DATETIME     DEFAULT NULL COMMENT '发布时间',
    create_by    BIGINT       DEFAULT NULL,
    create_time  DATETIME     DEFAULT NULL,
    update_by    BIGINT       DEFAULT NULL,
    update_time  DATETIME     DEFAULT NULL,
    deleted      TINYINT      DEFAULT 0 COMMENT '逻辑删除 0否 1是',
    PRIMARY KEY (id),
    KEY idx_fdv_form_version (form_id, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='表单定义版本快照';

-- ---------- form_data 冗余检索文本(字段值拼接) ----------
ALTER TABLE form_data ADD COLUMN search_text VARCHAR(2000) DEFAULT NULL COMMENT '冗余检索文本(字段值拼接, 供关键字搜索)';
-- utf8mb4 下 varchar(2000) 全列索引超 InnoDB 3072 字节上限, 使用前缀索引
ALTER TABLE form_data ADD KEY idx_fd_search (search_text(191));
