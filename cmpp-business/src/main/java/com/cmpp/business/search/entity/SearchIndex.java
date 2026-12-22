package com.cmpp.business.search.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 搜索索引库台账(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 忠实旧系统 Solr core 概念: 旧 {@code SearchHelper.getCoreName()} 生成
 * {@code nodeId_{nodeId}_from_{formId}}, 每个"节点 × 表单"一个索引库;
 * 新系统在 MySQL 内以 search_index 台账 + search_document 文档表承载本地引擎,
 * engine=SOLR 时预留外部 SolrCloud 适配(阶段10)。
 * </p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("search_index")
public class SearchIndex extends BaseEntity {

    /** 所属节点(雪花主键; 对齐旧 nodeId) */
    private Long nodeId;

    /** 表单定义 ID(FORM 域); CONTENT 域为空 */
    private Long formId;

    /** 索引业务域: FORM 表单数据 / CONTENT 内容 */
    private String bizType;

    /** 索引库名(忠实 nodeId_x_from_y; CONTENT 用 nodeId_x_from_content) */
    private String coreName;

    /** 索引显示名 */
    private String indexName;

    /** 字段索引配置 JSON(对齐旧 schemaConfig: f_name/f_type/l_allowSearch/l_allowSort/indexType) */
    private String schemaJson;

    /** 检索引擎: LOCAL=MySQL 本地(默认) / SOLR=外部 Solr(阶段10) */
    private String engine;

    /** 节点搜索主机(public/privateSearchHosts, SOLR 引擎使用) */
    private String searchHost;

    /** 状态: 0 正常 1 停用 2 重建中 */
    private Integer status;

    /** 索引文档数 */
    private Long docCount;

    /** 最近重建/增量同步时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastSyncTime;

    /** 备注 */
    private String remark;
}
