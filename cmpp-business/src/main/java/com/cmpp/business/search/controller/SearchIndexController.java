package com.cmpp.business.search.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.search.engine.SearchPage;
import com.cmpp.business.search.engine.SearchQuery;
import com.cmpp.business.search.engine.SolrSearchEngine;
import com.cmpp.business.search.entity.SearchIndex;
import com.cmpp.business.search.service.SearchIndexService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 设计时-搜索索引管理(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 对齐旧 {@code NewSearchAction}(索引库创建/更新/灌数据/搜索)与节点搜索配置,
 * 权限标识 search:index:list/add/edit/remove; 运行时检索见 {@link SearchRuntimeController}。
 * </p>
 */
@Tag(name = "平台支撑-搜索索引管理(设计时)")
@RestController
@RequestMapping("/api/v1/search/indexes")
@RequiredArgsConstructor
public class SearchIndexController {

    private final SearchIndexService searchIndexService;

    /** 阶段10d SOLR 物理引擎(状态诊断端点使用; 引擎本身由 SPI 自动装配) */
    private final SolrSearchEngine solrSearchEngine;

    @Operation(summary = "索引库分页")
    @GetMapping("/page")
    @SaCheckPermission("search:index:list")
    public Result<PageResult<SearchIndex>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                @RequestParam(defaultValue = "10") long pageSize,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) Long nodeId,
                                                @RequestParam(required = false) String bizType) {
        return Result.ok(searchIndexService.pageIndexes(pageNum, pageSize, keyword, nodeId, bizType));
    }

    @Operation(summary = "索引详情")
    @GetMapping("/{id}")
    @SaCheckPermission("search:index:list")
    public Result<SearchIndex> detail(@PathVariable Long id) {
        return Result.ok(searchIndexService.getIndex(id));
    }

    @Operation(summary = "新建索引(自动生成 core 名与字段 schema)")
    @PostMapping
    @SaCheckPermission("search:index:add")
    @OperLog(title = "搜索索引", businessType = OperLogType.INSERT)
    public Result<SearchIndex> create(@RequestBody SearchIndex index) {
        return Result.ok("创建成功", searchIndexService.createIndex(index));
    }

    @Operation(summary = "更新索引(名称/schema/主机/状态/备注)")
    @PutMapping
    @SaCheckPermission("search:index:edit")
    @OperLog(title = "搜索索引", businessType = OperLogType.UPDATE)
    public Result<SearchIndex> update(@RequestBody SearchIndex index) {
        return Result.ok("更新成功", searchIndexService.updateIndex(index));
    }

    @Operation(summary = "删除索引(连带删除索引文档)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("search:index:remove")
    @OperLog(title = "搜索索引", businessType = OperLogType.DELETE)
    public Result<Void> remove(@PathVariable Long id) {
        searchIndexService.deleteIndex(id);
        return Result.ok();
    }

    @Operation(summary = "全量重建索引(从 form_data/content 抽取)")
    @PostMapping("/{id}/rebuild")
    @SaCheckPermission("search:index:edit")
    @OperLog(title = "搜索索引重建", businessType = OperLogType.UPDATE)
    public Result<Map<String, Object>> rebuild(@PathVariable Long id) {
        return Result.ok("重建完成", searchIndexService.rebuildIndex(id));
    }

    @Operation(summary = "索引测试搜索(设计时)")
    @PostMapping("/{id}/test")
    @SaCheckPermission("search:index:list")
    public Result<SearchPage> testSearch(@PathVariable Long id, @RequestBody(required = false) SearchQuery query) {
        if (query == null) {
            query = new SearchQuery();
        }
        return Result.ok(searchIndexService.testSearch(id, query));
    }

    @Operation(summary = "SOLR 引擎状态(默认关闭/可达性/版本, 阶段10d)")
    @GetMapping("/solr/status")
    @SaCheckPermission("search:index:list")
    public Result<Map<String, Object>> solrStatus() {
        return Result.ok(solrSearchEngine.status());
    }
}
