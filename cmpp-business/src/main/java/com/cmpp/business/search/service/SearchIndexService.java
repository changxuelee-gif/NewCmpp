package com.cmpp.business.search.service;

import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.search.engine.SearchPage;
import com.cmpp.business.search.engine.SearchQuery;
import com.cmpp.business.search.entity.SearchIndex;
import com.cmpp.common.result.PageResult;

import java.util.Map;

/**
 * 搜索索引服务(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 对齐旧 {@code NewSearchAction}(索引库创建/更新/灌数据/搜索)与
 * {@code SearchPlugin/SearchHelper}(putData/deleteData/getData)的业务语义,
 * 实现索引台账管理、本地引擎重建、运行时检索与表单数据增量同步。
 * </p>
 */
public interface SearchIndexService {

    /** 设计时: 索引库分页 */
    PageResult<SearchIndex> pageIndexes(long pageNum, long pageSize, String keyword, Long nodeId, String bizType);

    /** 设计时: 索引详情 */
    SearchIndex getIndex(Long id);

    /** 设计时: 新建索引(自动生成 core_name、从表单配置提取字段 schema) */
    SearchIndex createIndex(SearchIndex index);

    /** 设计时: 更新索引(仅允许名称/schema/主机/状态/备注, 不改归属与 core) */
    SearchIndex updateIndex(SearchIndex index);

    /** 设计时: 删除索引(连带逻辑删除文档) */
    void deleteIndex(Long id);

    /** 设计时: 从 form_data/content 全量重建索引, 返回 docCount/costMs */
    Map<String, Object> rebuildIndex(Long id);

    /** 设计时: 索引测试搜索 */
    SearchPage testSearch(Long id, SearchQuery query);

    /** 运行时: 登录即可检索(节点授权安全底线在实现内收口) */
    SearchPage runtimeSearch(SearchQuery query);

    /** 表单提交后增量入索引(供 SearchIndexFormHook 调用, 异常由钩子隔离) */
    void onFormSubmitted(FormDef form, FormData data);

    /** 表单删除后从索引移除(供 SearchIndexFormHook 调用) */
    void onFormDeleted(FormDef form, FormData data);
}
