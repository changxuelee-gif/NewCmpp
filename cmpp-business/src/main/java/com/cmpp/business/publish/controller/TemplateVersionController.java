package com.cmpp.business.publish.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.publish.entity.TemplateVersion;
import com.cmpp.business.publish.service.TemplateVersionService;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 发布模板版本与预览(阶段8)。
 * <p>开发者: licx 2026-12。模板版本列表/回滚/在线渲染预览; 模板基础 CRUD 仍在 TemplateController。</p>
 *
 * @author licx
 */
@Tag(name = "动态发布-模板版本")
@RestController
@RequestMapping("/api/v1/templates")
@RequiredArgsConstructor
public class TemplateVersionController {

    private final TemplateVersionService versionService;

    @Operation(summary = "模板版本列表")
    @GetMapping("/{id}/versions")
    @SaCheckPermission("publish:page:list")
    public Result<List<TemplateVersion>> versions(@PathVariable Long id) {
        return Result.ok(versionService.versions(id));
    }

    @Operation(summary = "模板回滚到指定版本(复制为新版本)")
    @PostMapping("/{id}/rollback")
    @SaCheckPermission("publish:page:edit")
    public Result<Integer> rollback(@PathVariable Long id,
                                   @RequestParam Integer versionNo,
                                   @RequestParam(required = false) String changeNote) {
        return Result.ok(versionService.rollback(id, versionNo, changeNote));
    }

    @Operation(summary = "模板在线预览(渲染任意模板字符串)")
    @PostMapping("/preview")
    @SaCheckPermission("publish:page:list")
    public Result<String> preview(@RequestBody Map<String, Object> body) throws Exception {
        String content = body == null ? null : String.valueOf(body.getOrDefault("content", ""));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = body == null ? null : (Map<String, Object>) body.get("data");
        return Result.ok(versionService.preview(content, data));
    }
}
