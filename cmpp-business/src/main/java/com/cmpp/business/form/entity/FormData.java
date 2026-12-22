package com.cmpp.business.form.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 表单业务数据(JSON 混合存储, 对应旧库 503 张 frm_* 动态表的通用承载)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1 所有表单数据统一存 data_json; 阶段2 对高频/强查询表单可切换 PHYSICAL 物理表并由 cmpp-migration 迁移。
 * bizKey 对应旧 cmpp_version 中的 dataId, 便于迁移对账。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("form_data")
public class FormData extends BaseEntity {

    /** 表单定义 ID */
    private Long formId;
    /** 所属频道节点 ID */
    private Long nodeId;
    /** 业务主键(迁移对齐旧 dataId) */
    private String bizKey;
    /** 迁移批次 ID(frm_* 历史数据迁移时写入, 支持按批次回滚) */
    private String batchId;
    /** 表单数据 JSON(字段名 -> 值) */
    private String dataJson;
    /** 冗余检索文本(字段值拼接, 阶段2; 对应 V2 迁移 search_text 列) */
    private String searchText;
    /** 状态: 0 草稿 1 已提交/发布 */
    private Integer status;
}
