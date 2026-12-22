-- =====================================================================
-- 阶段 13b XList 列表视图配置驱动(保真旧 cmpp_listConfig + 运行时取数)
-- 旧系统对应:
--   cmpp_listConfig(listId PK auto, formId, name, config JSON/TEXT)
--     config.sourceType: default(表单物理表 ListHelper) / sql(自定义只读SQL) / url(外部数据源)
--     config.columns[] 列配置(title/tpl/field/width/align/tipTpl/isView/isWidthFree)
--     config.search[]/searchSvr[] 搜索项(field/title/op/ctrl/dataSourceType/dataSource/enable)
--     config.buttons.ext[] 自定义按钮(id/text/order/js/script/afterjs/isMenuItem)
--     config.pagesize/autoPagesize/defaultSort/neededFields/myTemplate/headInject/bodyInject/
--             extOnReadyJs/aferDataLoadInject/serverInject
--   旧 ListConfigAction.saveListConfig: 新增 insert 返回 listId; 更新 update; 每次保存写版本
--     (VersionHelper2 key=nodeId_formId_listId_list); copyListConfig 复制为 _copy; delListConfig 删除。
--   旧 XListAction: render 鉴权渲染 + data 取数(default/sql/url/service/bak) + delete 逐条权限
--     + runScript 服务端脚本注入; xlist_noauth 登录但免业务权限(跨节点)。
-- 新系统设计(忠实语义 + 实现层加固):
--   1) 补 node_id 节点(类租户)隔离 —— 旧表无 nodeId 列, 但旧系统 nodeId 仅用于版本key/脚本,
--      新系统按最强约束显式落 node_id, 数据归属清晰, 平滑迁移时由 migration/xlist 映射回填。
--   2) legacy_list_id 对齐旧 listId 做幂等迁移键。
--   3) config_json 原样承载旧设计器 JSON(含 sourceType/columns/search/buttons/注入等),
--      运行时下发前由 Service 复刻旧 ListConfig.getConfig() 清洗(移除设计时/脚本字段)。
--   4) form_list_config_version 复刻旧"每次保存留版本 + 历史回滚"。
--   5) default 数据源走 form_data.data_json(JSON 混合存储), 字段白名单 + JSON_EXTRACT 参数化;
--      sql 数据源强制只读 SELECT 并由服务端追加 limit(旧设计器禁止 order by/limit);
--      url 数据源服务端 HTTP 拉取并内存分页; serverInject 经 Rhino 原地二次处理 data。
-- 开发者: licx 2026-12 全新重构
-- =====================================================================

CREATE TABLE IF NOT EXISTS form_list_config (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    node_id         BIGINT       NOT NULL COMMENT '所属节点ID(类租户隔离, 旧表缺失, 新系统显式补齐)',
    form_id         BIGINT       NOT NULL COMMENT '关联表单定义 form_def.id',
    legacy_list_id  BIGINT       NULL COMMENT '旧 cmpp_listConfig.listId(迁移幂等键)',
    list_name       VARCHAR(200) NOT NULL COMMENT '列表名称(旧 name)',
    source_type     VARCHAR(16)  NOT NULL DEFAULT 'default' COMMENT '数据源: default表单数据/sql自定义SQL/url外部URL',
    config_json     MEDIUMTEXT   NOT NULL COMMENT 'XList 完整配置JSON(columns/search/buttons/注入/脚本等)',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 0草稿 1启用',
    version         INT          NOT NULL DEFAULT 1 COMMENT '配置版本号(每次更新+1)',
    create_by       BIGINT       NULL COMMENT '创建人ID',
    create_time     DATETIME     NULL COMMENT '创建时间',
    update_by       BIGINT       NULL COMMENT '更新人ID',
    update_time     DATETIME     NULL COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1删除',
    PRIMARY KEY (id),
    KEY idx_flc_node_form (node_id, form_id),
    KEY idx_flc_legacy (node_id, legacy_list_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='XList列表视图配置(保真旧cmpp_listConfig)';

CREATE TABLE IF NOT EXISTS form_list_config_version (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    node_id         BIGINT       NOT NULL COMMENT '所属节点ID',
    list_config_id  BIGINT       NOT NULL COMMENT 'form_list_config.id',
    version_no      INT          NOT NULL COMMENT '版本号(递增)',
    config_json     MEDIUMTEXT   NOT NULL COMMENT '该版本配置快照JSON',
    create_by       BIGINT       NULL COMMENT '操作人ID',
    create_time     DATETIME     NULL COMMENT '保存时间',
    PRIMARY KEY (id),
    KEY idx_flcv_list (list_config_id, version_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='XList列表配置版本快照(复刻旧VersionHelper2历史记录)';
