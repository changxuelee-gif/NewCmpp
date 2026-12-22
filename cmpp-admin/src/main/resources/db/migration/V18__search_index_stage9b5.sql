-- =====================================================================
-- 阶段 9b-5a 搜索子域重建(忠实旧 NewSearchAction/SearchHelper/SearchPlugin)
-- 开发者: licx 2026-12 全新重构
-- ---------------------------------------------------------------------
-- 旧系统搜索索引落在外部 Solr(CMPPSearch-2.0.1 / SearchService_V2/V3),
-- 索引库 core 命名规范: nodeId_{nodeId}_from_{formId}(见 SearchHelper.getCoreName)。
-- 本地开发环境无 Solr 集群, 本阶段在 MySQL 内建"索引台账 + 索引文档"两张表,
-- 由 LocalSearchEngine 提供等价的简单检索(AND/OR/NOT、字段限定、排序分页);
-- SolrCloud 物理适配(节点 public/privateSearchHosts)留待阶段10 独立服务切换,
-- search_index.engine 字段已预留 LOCAL/SOLR 切换。
-- 旧库 fmdb 无 MySQL 搜索表(索引在 Solr), 故本阶段不做旧索引数据导出,
-- 而是从新库 form_data/content 按索引重建(对齐旧 InitSearchService/重建索引语义)。
-- 注意: 逻辑删除表唯一索引不含 deleted 会在重建后再建时 Duplicate, 沿用 V10~V17
--       普通索引惯例, core_name/index_id+biz_id 幂等由服务层保证。
-- =====================================================================

CREATE TABLE IF NOT EXISTS search_index (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    node_id         BIGINT       NOT NULL COMMENT '所属节点(雪花; 对齐旧 nodeId)',
    form_id         BIGINT       NULL COMMENT '表单定义ID(FORM 域); CONTENT 域为空',
    biz_type        VARCHAR(16)  NOT NULL DEFAULT 'FORM' COMMENT '索引业务域: FORM 表单数据 / CONTENT 内容',
    core_name       VARCHAR(128) NOT NULL COMMENT '索引库名(忠实 nodeId_x_from_y; CONTENT 用 nodeId_x_from_content)',
    index_name      VARCHAR(128) NULL COMMENT '索引显示名',
    schema_json     MEDIUMTEXT   NULL COMMENT '字段索引配置(对齐旧 schemaConfig: f_name/f_type/l_allowSearch/l_allowSort/indexType)',
    engine          VARCHAR(16)  NOT NULL DEFAULT 'LOCAL' COMMENT '检索引擎: LOCAL=MySQL本地(默认) / SOLR=外部Solr(阶段10)',
    search_host     VARCHAR(255) NULL COMMENT '节点搜索主机(public/privateSearchHosts, SOLR 引擎使用)',
    status          TINYINT      NOT NULL DEFAULT 0 COMMENT '状态: 0正常 1停用 2重建中',
    doc_count       BIGINT       NOT NULL DEFAULT 0 COMMENT '索引文档数',
    last_sync_time  DATETIME     NULL COMMENT '最近重建/增量同步时间',
    remark          VARCHAR(255) NULL COMMENT '备注',
    create_by       BIGINT       NULL COMMENT '创建人ID',
    create_time     DATETIME     NULL COMMENT '创建时间',
    update_by       BIGINT       NULL COMMENT '更新人ID',
    update_time     DATETIME     NULL COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删 1已删',
    PRIMARY KEY (id),
    KEY idx_search_index_core (core_name),
    KEY idx_search_index_node_form (node_id, form_id),
    KEY idx_search_index_biz (biz_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='搜索索引库台账(阶段9b-5a, 对齐旧 Solr core)';

CREATE TABLE IF NOT EXISTS search_document (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    index_id      BIGINT       NOT NULL COMMENT 'search_index.id',
    node_id       BIGINT       NOT NULL COMMENT '所属节点(冗余, 便于按节点清理)',
    biz_type      VARCHAR(16)  NOT NULL COMMENT 'FORM / CONTENT',
    biz_id        BIGINT       NOT NULL COMMENT '业务数据ID(form_data.id / content.id)',
    title         VARCHAR(512) NULL COMMENT '标题/主检索字段',
    content_text  MEDIUMTEXT   NULL COMMENT '可检索全文(字段值拼接 / 正文去标签纯文本)',
    fields_json   MEDIUMTEXT   NULL COMMENT '字段值快照(字段过滤/结果展示)',
    create_by     BIGINT       NULL,
    create_time   DATETIME     NULL,
    update_by     BIGINT       NULL,
    update_time   DATETIME     NULL,
    deleted       TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删 1已删',
    PRIMARY KEY (id),
    KEY idx_search_doc_index_biz (index_id, biz_id),
    KEY idx_search_doc_node (node_id),
    KEY idx_search_doc_biz (biz_type, biz_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='搜索索引文档(本地引擎; 对齐旧 Solr document)';
