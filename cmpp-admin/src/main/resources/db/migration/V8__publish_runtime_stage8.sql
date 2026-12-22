-- =====================================================================
-- V8__publish_runtime_stage8.sql
-- 阶段8: 运行时前台 + 模板动态发布(单体统一渲染管线, ADR-05)
-- 开发者: licx 2026-12 全新重构
-- 说明:
--   1) page_def 合并旧 cmpp_dynamicpage(v1, 1197 行) 与 cmpp_dynamic2page(v2, 114 行);
--      旧架构为"后台管理 + 推送到独立 dynetty 前端服务器", 新系统在单体内重建
--      "URL 匹配 -> 页面定义 -> 数据池装配 -> FreeMarker 渲染 -> 缓存 -> 响应" 管线。
--   2) page_access_log 对应旧 cmpp_dynpagestatus(旧表 0 行), 新运行时主动落库 PV/耗时/缓存命中。
--   3) template_version 为模板编辑版本快照, 支持一键回滚(对齐阶段7 脚本版本体验)。
-- 旧库只读红线: 本脚本仅作用于本地 cmpp_new, 不触碰生产 RDS。
-- =====================================================================

-- 1. 动态发布页面定义 ---------------------------------------------------
CREATE TABLE IF NOT EXISTS page_def (
    id               BIGINT       NOT NULL COMMENT '雪花主键',
    node_id          BIGINT       DEFAULT NULL COMMENT '频道节点 ID(旧 nodeId, 如 19001)',
    page_code        VARCHAR(64)  NOT NULL COMMENT '页面业务编码, 前台入口 /p/{page_code}',
    page_name        VARCHAR(200) NOT NULL COMMENT '页面名称(旧 name)',
    page_url         VARCHAR(500) DEFAULT NULL COMMENT '前台访问路径(兼容旧 url, 如 /fm/read/...html)',
    domain           VARCHAR(200) DEFAULT NULL COMMENT '绑定域名(v2 domain, 如 ifm.ifeng.com)',
    description      VARCHAR(500) DEFAULT NULL COMMENT '页面描述(旧 description)',
    params_json      TEXT         COMMENT '参数定义 JSON 数组 [{name,type,desc}]',
    data_expression  VARCHAR(1000) DEFAULT NULL COMMENT '数据表达式(v2 dataExpression, 保留兼容)',
    template_id      BIGINT       DEFAULT NULL COMMENT '绑定模板 template_def.id',
    data_script_id   BIGINT       DEFAULT NULL COMMENT '数据池脚本 scr_script_def.id(旧 dynPage 类型)',
    cache_seconds    INT          NOT NULL DEFAULT 0 COMMENT '页面缓存秒数(旧 v2 cache_timeout), 0 表示不缓存',
    status           TINYINT      NOT NULL DEFAULT 0 COMMENT '状态: 0 草稿 1 已发布 2 已下线(旧 v2 -1 映射为 2)',
    statistics_url   VARCHAR(500) DEFAULT NULL COMMENT '统计上报地址(v2 statisticsUrl)',
    source           VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT '来源: manual / legacy_v1 / legacy_v2',
    legacy_id        VARCHAR(32)  DEFAULT NULL COMMENT '旧表主键(迁移幂等键)',
    version          INT          NOT NULL DEFAULT 1 COMMENT '页面定义版本号',
    publish_time     DATETIME     DEFAULT NULL COMMENT '最近发布时间',
    create_by        BIGINT       DEFAULT NULL,
    create_time      DATETIME     DEFAULT NULL,
    update_by        BIGINT       DEFAULT NULL,
    update_time      DATETIME     DEFAULT NULL,
    deleted          TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_page_code (page_code),
    KEY idx_page_url (page_url(191)),
    KEY idx_node_status (node_id, status),
    KEY idx_legacy_source (source, legacy_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态发布页面定义(阶段8, 合并旧 dynamicpage/dynamic2page)';

-- 2. 前台访问日志(对应旧 cmpp_dynpagestatus) ----------------------------
CREATE TABLE IF NOT EXISTS page_access_log (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    page_id      BIGINT       DEFAULT NULL COMMENT '页面 ID',
    page_code    VARCHAR(64)  DEFAULT NULL COMMENT '页面编码',
    page_url     VARCHAR(500) DEFAULT NULL COMMENT '实际访问路径',
    client_ip    VARCHAR(64)  DEFAULT NULL COMMENT '客户端 IP',
    user_agent   VARCHAR(500) DEFAULT NULL COMMENT 'User-Agent',
    cost_ms      BIGINT       NOT NULL DEFAULT 0 COMMENT '渲染耗时(毫秒)',
    cache_hit    TINYINT      NOT NULL DEFAULT 0 COMMENT '是否缓存命中: 0 否 1 是',
    status_code  INT          NOT NULL DEFAULT 200 COMMENT 'HTTP 状态码',
    access_time  DATETIME     DEFAULT NULL COMMENT '访问时间',
    PRIMARY KEY (id),
    KEY idx_pal_page_time (page_id, access_time),
    KEY idx_pal_access_time (access_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态页面前台访问日志(阶段8)';

-- 3. 模板版本快照 -------------------------------------------------------
CREATE TABLE IF NOT EXISTS template_version (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    template_id   BIGINT       NOT NULL COMMENT '模板 ID',
    version_no    INT          NOT NULL COMMENT '版本号(模板内递增)',
    template_code VARCHAR(64)  DEFAULT NULL COMMENT '模板编码(快照冗余)',
    template_name VARCHAR(128) DEFAULT NULL COMMENT '模板名称(快照冗余)',
    content       LONGTEXT     COMMENT '该版本 FreeMarker 模板内容',
    change_note    VARCHAR(500) DEFAULT NULL COMMENT '变更说明',
    create_by     BIGINT       DEFAULT NULL,
    create_time   DATETIME     DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_tv_template_ver (template_id, version_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='发布模板版本快照(阶段8)';

-- 4. 阶段8 菜单/权限种子由 DataInitRunner 幂等同步(动态发布目录 + 模板/页面/监控)
