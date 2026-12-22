package com.cmpp.business.content.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.content.entity.Content;
import com.cmpp.business.content.mapper.ContentMapper;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.datascope.DataScopeHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/**
 * 内容管理接口(阶段1 基础 CRUD + 发布/下线; 阶段4 细粒度权限)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Tag(name = "内容管理")
@RestController
@RequestMapping("/api/v1/contents")
@RequiredArgsConstructor
public class ContentController {

    private final ContentMapper contentMapper;
    /** 阶段9b-6b-2 数据权限/节点隔离助手 */
    private final DataScopeHelper dataScopeHelper;

    @Operation(summary = "分页查询内容")
    @GetMapping("/page")
    @SaCheckPermission("content:list")
    public Result<PageResult<Content>> page(@RequestParam(defaultValue = "1") long pageNum,
                                            @RequestParam(defaultValue = "10") long pageSize,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Integer status,
                                            @RequestParam(required = false) Long nodeId,
                                            @RequestParam(required = false) Long categoryId) {
        // 阶段9b-6b-2 节点访问授权收口(始终生效): 普通用户显式传入越权 nodeId 直接 10003
        dataScopeHelper.checkNodeAccessible(nodeId);
        Page<Content> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<Content> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.like(Content::getTitle, keyword);
        }
        if (status != null) {
            qw.eq(Content::getStatus, status);
        }
        if (nodeId != null) {
            qw.eq(Content::getNodeId, nodeId);
        }
        if (categoryId != null) {
            qw.eq(Content::getCategoryId, categoryId);
        }
        // 阶段9b-6b-2 行级数据范围(开关默认关): scope=2 本节点 / scope=3 本人; admin 与 scope=1 不追加
        dataScopeHelper.applyDataScope(qw, nodeId, "node_id", "create_by");
        qw.orderByDesc(Content::getId);
        contentMapper.selectPage(page, qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "内容详情")
    @GetMapping("/{id}")
    @SaCheckPermission("content:list")
    public Result<Content> detail(@PathVariable Long id) {
        return Result.ok(contentMapper.selectById(id));
    }

    @Operation(summary = "新增内容")
    @PostMapping
    @SaCheckPermission("content:add")
    public Result<Long> create(@RequestBody Content content) {
        if (content.getStatus() == null) {
            content.setStatus(0);
        }
        if (content.getViewCount() == null) {
            content.setViewCount(0L);
        }
        contentMapper.insert(content);
        return Result.ok(content.getId());
    }

    @Operation(summary = "更新内容")
    @PutMapping
    @SaCheckPermission("content:edit")
    public Result<Void> update(@RequestBody Content content) {
        contentMapper.updateById(content);
        return Result.ok();
    }

    @Operation(summary = "删除内容")
    @DeleteMapping("/{id}")
    @SaCheckPermission("content:remove")
    public Result<Void> delete(@PathVariable Long id) {
        contentMapper.deleteById(id);
        return Result.ok();
    }

    @Operation(summary = "发布内容(状态置为已发布并记录发布时间)")
    @PutMapping("/{id}/publish")
    @SaCheckPermission("content:publish")
    public Result<Void> publish(@PathVariable Long id) {
        Content update = new Content();
        update.setId(id);
        update.setStatus(2);
        update.setPublishTime(LocalDateTime.now());
        contentMapper.updateById(update);
        return Result.ok();
    }

    @Operation(summary = "下线内容")
    @PutMapping("/{id}/offline")
    @SaCheckPermission("content:publish")
    public Result<Void> offline(@PathVariable Long id) {
        Content update = new Content();
        update.setId(id);
        update.setStatus(3);
        contentMapper.updateById(update);
        return Result.ok();
    }
}
