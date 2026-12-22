package com.cmpp.business.search.engine;

import lombok.Data;

import java.util.Collections;
import java.util.List;

/**
 * 搜索分页结果(阶段 9b-5a)。
 * <p>开发者: licx 2026-12 全新重构。对齐旧 com.ifeng.cmpp.search.util_V2.Page 的 totalCount/result。</p>
 */
@Data
public class SearchPage {

    /** 当前页命中 */
    private List<SearchHit> records;

    /** 总命中数 */
    private long total;

    private long pageNum;

    private long pageSize;

    /**
     * 引擎级友好提示(阶段10d): 如 SOLR 未启用/不可达时返回空页并附带原因,
     * 不改变 records/total 结构, 设计时测试搜索可据此提示, 运行时可静默降级。
     */
    private String message;

    public SearchPage() {
    }

    public SearchPage(List<SearchHit> records, long total, long pageNum, long pageSize) {
        this.records = records;
        this.total = total;
        this.pageNum = pageNum;
        this.pageSize = pageSize;
    }

    public static SearchPage empty(long pageNum, long pageSize) {
        return new SearchPage(Collections.emptyList(), 0L, pageNum, pageSize);
    }
}
