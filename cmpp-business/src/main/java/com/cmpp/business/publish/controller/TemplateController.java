package com.cmpp.business.publish.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.publish.entity.TemplateDef;
import com.cmpp.business.publish.mapper.TemplateDefMapper;
import com.cmpp.business.publish.service.TemplateVersionService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 发布模板接口(阶段1 基础 CRUD; 阶段8 接入版本快照与渲染预览)。
 * <p>开发者: licx 2026-12 全新重构。模板为 FreeMarker 文本, 每次新增/编辑自动写 template_version 快照;
 * 版本列表/回滚/在线预览见 {@link TemplateVersionController}。</p>
 */
@Tag(name = "动态发布-模板")
@RestController
@RequestMapping("/api/v1/templates")
@RequiredArgsConstructor
public class TemplateController {

    private final TemplateDefMapper templateMapper;
    private final TemplateVersionService versionService;

    @Operation(summary = "分页查询模板")
    @GetMapping("/page")
    @SaCheckPermission("publish:page:list")
    public Result<PageResult<TemplateDef>> page(@RequestParam(defaultValue = "1") long pageNum,
                                               @RequestParam(defaultValue = "10") long pageSize,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) Long nodeId,
                                               @RequestParam(required = false) String templateType) {
        Page<TemplateDef> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<TemplateDef> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(TemplateDef::getTemplateName, keyword).or().like(TemplateDef::getTemplateCode, keyword));
        }
        if (nodeId != null) {
            qw.eq(TemplateDef::getNodeId, nodeId);
        }
        if (templateType != null && !templateType.isBlank()) {
            qw.eq(TemplateDef::getTemplateType, templateType);
        }
        qw.orderByDesc(TemplateDef::getId);
        templateMapper.selectPage(page, qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "模板详情")
    @GetMapping("/{id}")
    @SaCheckPermission("publish:page:list")
    public Result<TemplateDef> detail(@PathVariable Long id) {
        return Result.ok(templateMapper.selectById(id));
    }

    @Operation(summary = "新增模板(同时生成 v1 版本快照)")
    @PostMapping
    @SaCheckPermission("publish:page:add")
    public Result<Long> create(@RequestBody TemplateDef template) {
        if (template.getStatus() == null) {
            template.setStatus(0);
        }
        if (template.getTemplateType() == null || template.getTemplateType().isBlank()) {
            template.setTemplateType("page");
        }
        templateMapper.insert(template);
        versionService.snapshot(template, "新建模板");
        return Result.ok(template.getId());
    }

    @Operation(summary = "更新模板(同时生成新版本快照)")
    @PutMapping
    @SaCheckPermission("publish:page:edit")
    public Result<Void> update(@RequestBody TemplateDef template) {
        templateMapper.updateById(template);
        TemplateDef latest = templateMapper.selectById(template.getId());
        if (latest != null) {
            versionService.snapshot(latest, "编辑保存");
        }
        return Result.ok();
    }

    @Operation(summary = "删除模板")
    @DeleteMapping("/{id}")
    @SaCheckPermission("publish:page:remove")
    public Result<Void> delete(@PathVariable Long id) {
        templateMapper.deleteById(id);
        return Result.ok();
    }
}
