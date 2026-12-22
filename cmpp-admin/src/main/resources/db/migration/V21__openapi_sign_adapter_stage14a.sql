-- =====================================================================
-- CMPP 全新重构 · 阶段 14a 开放接口签名鉴权(商用增强) + 字段适配器(保真旧 XAdapter)
-- 开发者: licx 2026-12 全新重构
--
-- 【重要事实核对(方法级研读旧源码)】
--   旧 cmpp_web 的开放接口体系(InterfaceInterceptor / Interface 模型 / InterfaceManageAction)
--   只有 reqlogin 登录态控制, 旧 Interface 模型字段为 name/creator/createdate/params/description/
--   script/template/reqlogin, 【没有】appKey/appSecret/HMAC 签名机制。阶段12 报告"旧签名校验"为
--   清单级误判, 本阶段的 appKey 签名属于【商用安全增强】, 默认 sign_required=0 完全保留旧匿名/登录链路。
--
-- 【保真部分: 字段适配器】
--   旧 XAdapterAction + AdapterService:
--     节点环境变量 KEY_docFieldAdapterCfg / KEY_columnFieldAdapterCfg =
--       {sysFormId, localFormId, listId, map:{外部字段:内部字段}}
--     AdapterService:
--       getInAdapterFd  入参字段列表 外部->内部(id 保留, 无映射去除)
--       getInAdapterQ   查询条件 value:field 外部->内部
--       getInAdapterSort 排序 JSON 数组 field 外部->内部
--       getOutAdapterData 出参 {totalCount,data:[...]} 内部->外部(reverseMap)
--     XAdapterAction.docListData/columnListData 组装 dataPool 后跑 common.docsysform/common.columnsysform 脚本。
--   新系统用独立表 open_field_adapter 承载(便于后台管理/测试/迁移), 运行时复用阶段13b XList 取数与 Rhino 脚本。
--
-- 说明: app_key 用普通索引而非唯一索引, 规避逻辑删除后同 key 重建的唯一约束冲突(沿用 V13/V20 教训);
--       app_secret 库内 AES/GCM 密文存储, 明文仅在创建/重置时返回一次。
-- =====================================================================

-- 1. 开放接口应用凭证(签名增强; 旧系统无此表)
CREATE TABLE IF NOT EXISTS `open_app_credential` (
    `id`                    BIGINT       NOT NULL COMMENT '雪花主键',
    `node_id`               BIGINT       NULL COMMENT '所属节点 sys_node.id(类租户隔离)',
    `app_key`               VARCHAR(64)  NOT NULL COMMENT '调用方 AppKey(请求头 X-App-Key)',
    `app_secret_cipher`     VARCHAR(512)  NOT NULL COMMENT 'AppSecret 的 AES/GCM 密文(Base64, 含 IV)',
    `app_name`              VARCHAR(100) NULL COMMENT '应用名称',
    `status`                TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 0 停用 1 启用',
    `expire_time`            DATETIME     NULL COMMENT '过期时间(空=永不过期)',
    `allowed_interface_ids` TEXT         NULL COMMENT '允许调用的 open_interface.id JSON 数组(空=全部)',
    `remark`                VARCHAR(500) NULL COMMENT '备注',
    `create_by`             BIGINT       NULL COMMENT '创建人ID',
    `create_time`           DATETIME     NULL COMMENT '创建时间',
    `update_by`             BIGINT       NULL COMMENT '更新人ID',
    `update_time`           DATETIME     NULL COMMENT '更新时间',
    `deleted`               TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0 正常 1 删除',
    PRIMARY KEY (`id`),
    KEY `idx_oac_appkey` (`app_key`),
    KEY `idx_oac_node` (`node_id`),
    KEY `idx_oac_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='开放接口应用凭证(阶段14a 签名增强, 旧系统无)';

-- 2. 字段适配器(保真旧 XAdapterAction/AdapterService 节点级字段映射)
CREATE TABLE IF NOT EXISTS `open_field_adapter` (
    `id`             BIGINT       NOT NULL COMMENT '雪花主键',
    `node_id`        BIGINT       NOT NULL COMMENT '所属节点 sys_node.id',
    `adapter_code`   VARCHAR(64)  NOT NULL COMMENT '适配器编码(节点内唯一, 如 doc/column/custom)',
    `adapter_name`   VARCHAR(200) NOT NULL COMMENT '适配器名称',
    `adapter_type`   VARCHAR(16)  NOT NULL DEFAULT 'custom' COMMENT '类型: doc 文章 / column 栏目 / custom 自定义',
    `sys_form_id`    BIGINT       NULL COMMENT '旧 sysFormId: 对外视图表单(渲染 XList 视图)',
    `local_form_id`  BIGINT       NULL COMMENT '旧 localFormId: 本地数据表单(取数来源)',
    `list_id`        BIGINT       NULL COMMENT '关联 form_list_config.id(阶段13b XList 配置)',
    `field_map`      MEDIUMTEXT   NULL COMMENT '字段映射 JSON: {外部字段:内部字段}',
    `in_script_key`  VARCHAR(128) NULL COMMENT '服务端转换脚本 key(旧 common.docsysform/common.columnsysform)',
    `status`         TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 0 停用 1 启用',
    `remark`         VARCHAR(500) NULL COMMENT '备注',
    `create_by`      BIGINT       NULL COMMENT '创建人ID',
    `create_time`    DATETIME     NULL COMMENT '创建时间',
    `update_by`      BIGINT       NULL COMMENT '更新人ID',
    `update_time`    DATETIME     NULL COMMENT '更新时间',
    `deleted`        TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0 正常 1 删除',
    PRIMARY KEY (`id`),
    KEY `idx_ofa_node_code` (`node_id`, `adapter_code`),
    KEY `idx_ofa_type` (`adapter_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='开放接口字段适配器(阶段14a 保真旧 XAdapter)';

-- 3. open_interface 增加签名开关与适配器绑定(默认 0/NULL, 不影响 9b-3 存量 1010 条接口)
ALTER TABLE `open_interface`
    ADD COLUMN `sign_required` TINYINT NOT NULL DEFAULT 0 COMMENT '是否强制 AppKey 签名: 0 否(旧匿名/登录链路) 1 是(商用增强)' AFTER `req_login`,
    ADD COLUMN `adapter_id`    BIGINT NULL COMMENT '绑定的字段适配器 open_field_adapter.id' AFTER `sign_required`;

-- 4. 调用审计日志增加签名与适配器溯源
ALTER TABLE `open_api_call_log`
    ADD COLUMN `app_key`     VARCHAR(64) NULL COMMENT '调用方 AppKey(签名增强)' AFTER `caller_name`,
    ADD COLUMN `sign_result` VARCHAR(16) NULL COMMENT '签名校验结果: PASS/FAIL/SKIP' AFTER `app_key`,
    ADD COLUMN `adapter_id`  BIGINT      NULL COMMENT '命中的字段适配器 ID' AFTER `sign_result`;
