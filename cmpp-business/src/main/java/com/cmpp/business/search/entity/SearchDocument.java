package com.cmpp.business.search.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 搜索索引文档(阶段 9b-5a, 本地引擎)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 对齐旧 Solr document: 一条业务数据(form_data / content)对应一条索引文档,
 * 以 (index_id, biz_id) 幂等 upsert; content_text 为可检索全文, fields_json 为字段快照。
 * </p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("search_document")
public class SearchDocument extends BaseEntity {

    /** search_index.id */
    private Long indexId;

    /** 所属节点(冗余, 便于按节点清理) */
    private Long nodeId;

    /** 业务域: FORM / CONTENT */
    private String bizType;

    /** 业务数据 ID(form_data.id / content.id) */
    private Long bizId;

    /** 标题/主检索字段 */
    private String title;

    /** 可检索全文(字段值拼接 / 正文去标签纯文本) */
    private String contentText;

    /** 字段值快照(JSON, 字段过滤/结果展示) */
    private String fieldsJson;
}
