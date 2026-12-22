package com.cmpp.business.form.xlist.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * XList 列表视图配置(保真旧库 cmpp_listConfig)。
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 旧系统: cmpp_listConfig(listId, formId, name, config), config 为设计器 collectListCfg 产出的 JSON,
 * sourceType=default/sql/url; 旧表无 nodeId 列, 新系统显式补 node_id 做节点(类租户)隔离。
 * </p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("form_list_config")
public class FormListConfig extends BaseEntity {

    /** 所属节点 ID(类租户隔离) */
    private Long nodeId;

    /** 关联表单定义 form_def.id */
    private Long formId;

    /** 旧 cmpp_listConfig.listId(迁移幂等键) */
    private Long legacyListId;

    /** 列表名称(旧 name) */
    private String listName;

    /** 数据源类型: default / sql / url */
    private String sourceType;

    /** XList 完整配置 JSON(columns/search/searchSvr/buttons/注入/serverInject 等) */
    private String configJson;

    /** 状态: 0 草稿 1 启用 */
    private Integer status;

    /** 配置版本号(每次更新 +1) */
    private Integer version;
}
