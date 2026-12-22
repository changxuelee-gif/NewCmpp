package com.cmpp.business.subscription.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.subscription.entity.SubSource;
import com.cmpp.business.subscription.service.SubSubscriptionService;
import com.cmpp.business.subscription.service.SubSourceService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 数据订阅-数据源管理端(阶段 9b-4, 对齐旧 SourceAction 数据源段)。
 *
 * @author licx 2026-12
 */
@Tag(name = "数据订阅-数据源(9b-4)")
@RestController
@RequestMapping("/api/v1/sub/sources")
@RequiredArgsConstructor
public class SubSourceController {

    private final SubSourceService sourceService;
    private final SubSubscriptionService subscriptionService;
    private final ObjectMapper objectMapper;

    @Operation(summary = "数据源分页")
    @GetMapping("/page")
    @SaCheckPermission("sub:source:list")
    public Result<PageResult<SubSource>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long nodeId) {
        return Result.ok(sourceService.page(pageNum, pageSize, keyword, nodeId));
    }

    @Operation(summary = "数据源概览统计")
    @GetMapping("/stats")
    @SaCheckPermission("sub:source:list")
    public Result<Map<String, Object>> stats() {
        return Result.ok(sourceService.stats());
    }

    @Operation(summary = "数据源详情")
    @GetMapping("/{id}")
    @SaCheckPermission("sub:source:list")
    public Result<SubSource> detail(@PathVariable Long id) {
        return Result.ok(sourceService.detail(id));
    }

    @Operation(summary = "新建数据源")
    @PostMapping
    @SaCheckPermission("sub:source:add")
    public Result<SubSource> create(@RequestBody SubSource body) {
        return Result.ok(sourceService.create(body));
    }

    @Operation(summary = "修改数据源")
    @PutMapping("/{id}")
    @SaCheckPermission("sub:source:edit")
    public Result<Void> update(@PathVariable Long id, @RequestBody SubSource body) {
        sourceService.update(id, body);
        return Result.ok();
    }

    @Operation(summary = "删除数据源(级联删除订阅)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("sub:source:remove")
    public Result<Void> delete(@PathVariable Long id) {
        sourceService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "解析绑定表单的字段清单(对齐旧 fieldList)")
    @GetMapping("/form-fields")
    @SaCheckPermission("sub:source:list")
    public Result<List<Map<String, Object>>> formFields(@RequestParam Long formId) {
        return Result.ok(sourceService.formFields(formId));
    }

    @Operation(summary = "旧 cmpp_source + cmpp_source_subscribe 幂等导入")
    @PostMapping("/import")
    @SaCheckPermission("sub:source:import")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> sources = objectMapper.convertValue(
                body == null ? null : body.get("sources"), new TypeReference<List<Map<String, Object>>>() {
                });
        List<Map<String, Object>> subscriptions = objectMapper.convertValue(
                body == null ? null : body.get("subscriptions"), new TypeReference<List<Map<String, Object>>>() {
                });
        // 先导数据源拿到 oldId->newId 映射, 再导订阅挂接
        Map<String, Object> sourceResult = sourceService.importSources(sources);
        @SuppressWarnings("unchecked")
        Map<Long, Long> idMap = (Map<Long, Long>) sourceResult.get("idMap");
        Map<String, Object> subResult = subscriptionService.importSubscriptions(subscriptions, idMap);
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("source", sourceResult);
        result.put("subscription", subResult);
        return Result.ok(result);
    }
}
