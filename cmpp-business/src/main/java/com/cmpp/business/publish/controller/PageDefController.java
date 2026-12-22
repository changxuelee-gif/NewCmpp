package com.cmpp.business.publish.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.publish.entity.PageDef;
import com.cmpp.business.publish.service.PageDefService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 动态发布-页面定义管理(阶段8)。
 * <p>开发者: licx 2026-12。对应旧 cmpp_dynamicpage/cmpp_dynamic2page 的后台管理,
 * 新增发布/下线/缓存失效/旧页面迁移导入。前台匿名渲染见 PublishRuntimeController。</p>
 *
 * @author licx
 */
@Tag(name = "动态发布-页面定义")
@RestController
@RequestMapping("/api/v1/publish/pages")
@RequiredArgsConstructor
public class PageDefController {

    private final PageDefService pageService;

    @Operation(summary = "分页查询页面定义")
    @GetMapping("/page")
    @SaCheckPermission("publish:page:list")
    public Result<PageResult<PageDef>> page(@RequestParam(defaultValue = "1") long pageNum,
                                            @RequestParam(defaultValue = "10") long pageSize,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Integer status,
                                            @RequestParam(required = false) String source,
                                            @RequestParam(required = false) Long nodeId) {
        return Result.ok(pageService.page(pageNum, pageSize, keyword, status, source, nodeId));
    }

    @Operation(summary = "页面详情")
    @GetMapping("/{id}")
    @SaCheckPermission("publish:page:list")
    public Result<PageDef> detail(@PathVariable Long id) {
        return Result.ok(pageService.detail(id));
    }

    @Operation(summary = "新增页面")
    @PostMapping
    @SaCheckPermission("publish:page:add")
    public Result<Long> create(@RequestBody PageDef page) {
        return Result.ok(pageService.create(page));
    }

    @Operation(summary = "更新页面")
    @PutMapping
    @SaCheckPermission("publish:page:edit")
    public Result<Void> update(@RequestBody PageDef page) {
        pageService.update(page);
        return Result.ok();
    }

    @Operation(summary = "删除页面")
    @DeleteMapping("/{id}")
    @SaCheckPermission("publish:page:remove")
    public Result<Void> remove(@PathVariable Long id) {
        pageService.remove(id);
        return Result.ok();
    }

    @Operation(summary = "发布页面(状态置已发布并清缓存)")
    @PostMapping("/{id}/publish")
    @SaCheckPermission("publish:page:publish")
    public Result<Void> publish(@PathVariable Long id) {
        pageService.publish(id);
        return Result.ok();
    }

    @Operation(summary = "下线页面")
    @PostMapping("/{id}/offline")
    @SaCheckPermission("publish:page:publish")
    public Result<Void> offline(@PathVariable Long id) {
        pageService.offline(id);
        return Result.ok();
    }

    @Operation(summary = "失效单页缓存")
    @PostMapping("/{id}/evict")
    @SaCheckPermission("publish:page:cache")
    public Result<Integer> evict(@PathVariable Long id) {
        return Result.ok(pageService.evict(id));
    }

    @Operation(summary = "清空全部页面缓存")
    @PostMapping("/evict-all")
    @SaCheckPermission("publish:page:cache")
    public Result<Integer> evictAll() {
        return Result.ok(pageService.evictAll());
    }

    @Operation(summary = "当前缓存快照")
    @GetMapping("/cache")
    @SaCheckPermission("publish:page:list")
    public Result<List<Map<String, Object>>> cache() {
        return Result.ok(pageService.cacheSnapshot());
    }

    @Operation(summary = "旧动态页面批量迁移导入(幂等)")
    @PostMapping("/import-legacy")
    @SaCheckPermission("publish:page:add")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, List<Map<String, Object>>> body) {
        return Result.ok(pageService.importLegacy(body == null ? null : body.get("items")));
    }
}
