package com.cmpp.business.search.engine;

import lombok.Data;

import java.util.Map;

/**
 * 搜索命中结果(阶段 9b-5a)。
 * <p>开发者: licx 2026-12 全新重构。对齐旧 SearchHelper.processSearchResult 的 Map 结果集。</p>
 */
@Data
public class SearchHit {

    /** 业务数据 ID(form_data.id / content.id) */
    private Long bizId;

    /** 标题 */
    private String title;

    /** 内容摘要(截断) */
    private String contentText;

    /** 字段快照(按 fields 过滤后) */
    private Map<String, Object> fields;

    /** 相关度评分(本地 LIKE 引擎不打分, 预留 Solr) */
    private Float score;

    public SearchHit() {
    }

    public SearchHit(Long bizId, String title, String contentText, Map<String, Object> fields) {
        this.bizId = bizId;
        this.title = title;
        this.contentText = contentText;
        this.fields = fields;
    }
}
