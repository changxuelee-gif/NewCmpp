package com.cmpp.business.search.controller;

import com.cmpp.business.search.engine.SearchPage;
import com.cmpp.business.search.engine.SearchQuery;
import com.cmpp.business.search.service.SearchIndexService;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 运行时搜索接口(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 对齐旧运行时 {@code /runtime/search} 与 SearchPlugin.getData: 业务操作人员登录即可检索,
 * 不挂设计时 {@code @SaCheckPermission}; 节点访问授权由 SearchIndexService 内 DataScopeHelper 兜底。
 * 与 9b-6b-2b 的 {@code /portal/runtime/search}(content LIKE) 并存: 本接口支持"节点×表单"通用索引。
 * </p>
 */
@Tag(name = "运行时-通用搜索(登录即可)")
@RestController
@RequestMapping("/api/v1/search/runtime")
@RequiredArgsConstructor
public class SearchRuntimeController {

    private final SearchIndexService searchIndexService;

    @Operation(summary = "运行时通用搜索(节点×表单/内容索引)")
    @GetMapping
    public Result<SearchPage> search(@RequestParam(required = false) Long nodeId,
                                     @RequestParam(required = false) Long formId,
                                     @RequestParam(required = false) String bizType,
                                     @RequestParam(required = false) String keyword,
                                     @RequestParam(required = false) List<String> fields,
                                     @RequestParam(required = false) String sortField,
                                     @RequestParam(required = false) String sortOrder,
                                     @RequestParam(defaultValue = "1") long pageNum,
                                     @RequestParam(defaultValue = "10") long pageSize) {
        SearchQuery query = new SearchQuery();
        query.setNodeId(nodeId);
        query.setFormId(formId);
        query.setBizType(bizType);
        query.setKeyword(keyword);
        query.setFields(fields);
        query.setSortField(sortField);
        query.setSortOrder(sortOrder);
        query.setPageNum(pageNum);
        query.setPageSize(pageSize);
        return Result.ok(searchIndexService.runtimeSearch(query));
    }
}
