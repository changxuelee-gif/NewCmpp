package com.cmpp.business.search.engine;

import com.cmpp.business.search.entity.SearchDocument;
import com.cmpp.business.search.entity.SearchIndex;

import java.util.Collection;

/**
 * 搜索引擎抽象(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 旧系统由 SearchService_V2/SearchService_V3 对接外部 Solr; 新系统抽象为可插拔引擎:
 * <ul>
 *   <li>{@link LocalSearchEngine}: MySQL 文档表本地检索(默认, 本地可带库冒烟);</li>
 *   <li>SOLR 引擎: 阶段10 对接节点 public/privateSearchHosts 的 SolrCloud, 实现本接口即可切换。</li>
 * </ul>
 * 引擎只负责"单索引内的检索与文档增删", 索引台账定位、业务数据抽取与重建由 SearchIndexService 负责。
 * </p>
 */
public interface SearchEngine {

    /** 引擎编码, 与 search_index.engine 对应(LOCAL/SOLR) */
    String engineCode();

    /** 按查询条件在指定索引内检索 */
    SearchPage search(SearchQuery query);

    /** 新增/更新一条索引文档(按 index_id+biz_id 幂等) */
    void upsert(SearchIndex index, SearchDocument document);

    /** 按业务 ID 批量删除索引文档 */
    void deleteByBiz(SearchIndex index, Collection<Long> bizIds);

    /** 引擎健康检查(本地引擎恒可用; Solr 引擎 ping 搜索主机) */
    boolean ping();
}
