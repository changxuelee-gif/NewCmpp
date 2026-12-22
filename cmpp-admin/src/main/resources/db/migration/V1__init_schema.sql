-- =====================================================================
-- CMPP 全新重构平台 V1 初始化 Schema (licx 2026-12)
-- 数据库: MySQL 8.0+, 字符集 utf8mb4, 引擎 InnoDB
-- 说明: 阶段1 MVP 核心表; 旧库 cmpp_* 系统表与 frm_* 动态表的迁移由 cmpp-migration 负责(ADR-09)。
-- 所有业务表统一审计字段: create_by/create_time/update_by/update_time/deleted。
-- =====================================================================
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ---------- 系统管理: 频道节点(映射旧 cmpp_node 11 节点) ----------
CREATE TABLE IF NOT EXISTS sys_node (
    id            BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    node_code     VARCHAR(32)  NOT NULL COMMENT '旧节点编码, 如 19001',
    node_name     VARCHAR(128) NOT NULL COMMENT '节点名称',
    domain        VARCHAR(255) DEFAULT NULL COMMENT '对外域名',
    env           VARCHAR(16)  DEFAULT 'prod' COMMENT '环境 prod/test/dev',
    status        TINYINT      DEFAULT 0 COMMENT '状态 0启用 1停用',
    remark        VARCHAR(500) DEFAULT NULL COMMENT '备注',
    create_by     BIGINT       DEFAULT NULL,
    create_time   DATETIME     DEFAULT NULL,
    update_by     BIGINT       DEFAULT NULL,
    update_time   DATETIME     DEFAULT NULL,
    deleted       TINYINT      DEFAULT 0 COMMENT '逻辑删除 0否 1是',
    PRIMARY KEY (id),
    KEY idx_node_code (node_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='频道节点';

-- ---------- 系统管理: 用户(映射旧 cmpp_user) ----------
CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT       NOT NULL COMMENT '主键',
    node_id         BIGINT       DEFAULT NULL COMMENT '所属节点ID',
    username        VARCHAR(64)  NOT NULL COMMENT '登录账号',
    password        VARCHAR(128) NOT NULL COMMENT 'BCrypt密码哈希',
    cn_name         VARCHAR(64)  DEFAULT NULL COMMENT '姓名',
    email           VARCHAR(128) DEFAULT NULL,
    phone           VARCHAR(32)  DEFAULT NULL,
    avatar          VARCHAR(512) DEFAULT NULL,
    status          TINYINT      DEFAULT 0 COMMENT '0正常 1停用',
    last_login_time DATETIME     DEFAULT NULL,
    last_login_ip   VARCHAR(64)  DEFAULT NULL,
    remark          VARCHAR(500) DEFAULT NULL,
    create_by       BIGINT       DEFAULT NULL,
    create_time     DATETIME     DEFAULT NULL,
    update_by       BIGINT       DEFAULT NULL,
    update_time     DATETIME     DEFAULT NULL,
    deleted         TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_username (username),
    KEY idx_user_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户';

-- ---------- 系统管理: 角色 ----------
CREATE TABLE IF NOT EXISTS sys_role (
    id          BIGINT       NOT NULL,
    node_id     BIGINT       DEFAULT 0 COMMENT '0=全局角色',
    role_code   VARCHAR(64)  NOT NULL COMMENT '角色编码',
    role_name   VARCHAR(64)  NOT NULL COMMENT '角色名称',
    data_scope  TINYINT      DEFAULT 1 COMMENT '数据范围 1全部 2本节点 3本人',
    status      TINYINT      DEFAULT 0,
    remark      VARCHAR(500) DEFAULT NULL,
    create_by   BIGINT       DEFAULT NULL,
    create_time DATETIME     DEFAULT NULL,
    update_by   BIGINT       DEFAULT NULL,
    update_time DATETIME     DEFAULT NULL,
    deleted     TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_role_code (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色';

-- ---------- 系统管理: 菜单/权限 ----------
CREATE TABLE IF NOT EXISTS sys_menu (
    id          BIGINT       NOT NULL,
    parent_id   BIGINT       DEFAULT 0 COMMENT '父菜单ID, 0为根',
    menu_name   VARCHAR(64)  NOT NULL,
    menu_type   CHAR(1)      DEFAULT 'C' COMMENT 'M目录 C菜单 F按钮',
    path        VARCHAR(255) DEFAULT NULL,
    component   VARCHAR(255) DEFAULT NULL,
    perms       VARCHAR(128) DEFAULT NULL COMMENT '权限标识',
    icon        VARCHAR(64)  DEFAULT NULL,
    sort_no     INT          DEFAULT 0,
    visible     TINYINT      DEFAULT 0 COMMENT '0显示 1隐藏',
    status      TINYINT      DEFAULT 0,
    create_by   BIGINT       DEFAULT NULL,
    create_time DATETIME     DEFAULT NULL,
    update_by   BIGINT       DEFAULT NULL,
    update_time DATETIME     DEFAULT NULL,
    deleted     TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='菜单权限';

-- ---------- 系统管理: 用户-角色 ----------
CREATE TABLE IF NOT EXISTS sys_user_role (
    id      BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_ur_user (user_id),
    KEY idx_ur_role (role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户角色关联';

-- ---------- 系统管理: 角色-菜单 ----------
CREATE TABLE IF NOT EXISTS sys_role_menu (
    id      BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    menu_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_rm_role (role_id),
    KEY idx_rm_menu (menu_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色菜单关联';

-- ---------- 表单引擎: 表单定义(映射旧 cmpp_formconfig) ----------
CREATE TABLE IF NOT EXISTS form_def (
    id          BIGINT       NOT NULL,
    node_id     BIGINT       DEFAULT NULL,
    form_code   VARCHAR(64)  NOT NULL COMMENT '表单编码(对齐旧formId)',
    form_name   VARCHAR(128) NOT NULL,
    table_name  VARCHAR(128) DEFAULT NULL COMMENT '物理表名(PHYSICAL模式)',
    config_json LONGTEXT     COMMENT '设计器配置JSON',
    status      TINYINT      DEFAULT 0 COMMENT '0草稿 1已发布',
    version     INT          DEFAULT 1,
    remark      VARCHAR(500) DEFAULT NULL,
    create_by   BIGINT       DEFAULT NULL,
    create_time DATETIME     DEFAULT NULL,
    update_by   BIGINT       DEFAULT NULL,
    update_time DATETIME     DEFAULT NULL,
    deleted     TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_form_code (form_code),
    KEY idx_form_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='表单定义';

-- ---------- 表单引擎: 表单数据(JSON混合存储, 承载旧503张frm_*表) ----------
CREATE TABLE IF NOT EXISTS form_data (
    id          BIGINT   NOT NULL,
    form_id     BIGINT   NOT NULL,
    node_id     BIGINT   DEFAULT NULL,
    biz_key     VARCHAR(64) DEFAULT NULL COMMENT '业务主键(对齐旧dataId)',
    data_json   LONGTEXT COMMENT '表单数据JSON',
    status      TINYINT  DEFAULT 0,
    create_by   BIGINT   DEFAULT NULL,
    create_time DATETIME DEFAULT NULL,
    update_by   BIGINT   DEFAULT NULL,
    update_time DATETIME DEFAULT NULL,
    deleted     TINYINT  DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_fd_form (form_id),
    KEY idx_fd_bizkey (biz_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='表单业务数据';

-- ---------- 内容管理 ----------
CREATE TABLE IF NOT EXISTS content (
    id            BIGINT       NOT NULL,
    node_id       BIGINT       DEFAULT NULL,
    category_id   BIGINT       DEFAULT NULL,
    title         VARCHAR(255) NOT NULL,
    subtitle      VARCHAR(255) DEFAULT NULL,
    summary       VARCHAR(1000) DEFAULT NULL,
    cover_url     VARCHAR(512) DEFAULT NULL,
    content_html  LONGTEXT,
    author        VARCHAR(64)  DEFAULT NULL,
    source        VARCHAR(128) DEFAULT NULL,
    status        TINYINT      DEFAULT 0 COMMENT '0草稿 1待审 2已发布 3下线',
    sort_no       INT          DEFAULT 0,
    view_count    BIGINT       DEFAULT 0,
    publish_time  DATETIME     DEFAULT NULL,
    create_by     BIGINT       DEFAULT NULL,
    create_time   DATETIME     DEFAULT NULL,
    update_by     BIGINT       DEFAULT NULL,
    update_time   DATETIME     DEFAULT NULL,
    deleted       TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_content_node_status (node_id, status),
    KEY idx_content_category (category_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容';

-- ---------- 资源库 ----------
CREATE TABLE IF NOT EXISTS resource_file (
    id            BIGINT       NOT NULL,
    node_id       BIGINT       DEFAULT NULL,
    folder_id     BIGINT       DEFAULT NULL,
    file_name     VARCHAR(255) NOT NULL,
    original_name VARCHAR(255) DEFAULT NULL,
    file_url      VARCHAR(512) DEFAULT NULL,
    file_size     BIGINT       DEFAULT 0,
    content_type  VARCHAR(128) DEFAULT NULL,
    storage_type  VARCHAR(16)  DEFAULT 'local',
    md5           VARCHAR(64)  DEFAULT NULL,
    create_by     BIGINT       DEFAULT NULL,
    create_time   DATETIME     DEFAULT NULL,
    update_by     BIGINT       DEFAULT NULL,
    update_time   DATETIME     DEFAULT NULL,
    deleted       TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_rf_folder (folder_id),
    KEY idx_rf_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='资源文件';

-- ---------- 动态发布模板 ----------
CREATE TABLE IF NOT EXISTS template_def (
    id            BIGINT       NOT NULL,
    node_id       BIGINT       DEFAULT NULL,
    template_code VARCHAR(64)  NOT NULL,
    template_name VARCHAR(128) NOT NULL,
    template_type VARCHAR(16)  DEFAULT 'page' COMMENT 'page页面 block片段',
    content       LONGTEXT     COMMENT 'FreeMarker模板内容',
    status        TINYINT      DEFAULT 0,
    remark        VARCHAR(500) DEFAULT NULL,
    create_by     BIGINT       DEFAULT NULL,
    create_time   DATETIME     DEFAULT NULL,
    update_by     BIGINT       DEFAULT NULL,
    update_time   DATETIME     DEFAULT NULL,
    deleted       TINYINT      DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_tpl_code (template_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='发布模板';

SET FOREIGN_KEY_CHECKS = 1;
