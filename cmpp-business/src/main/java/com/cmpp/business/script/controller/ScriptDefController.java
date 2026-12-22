package com.cmpp.business.script.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.business.script.dto.ScriptDefSaveDTO;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.entity.ScriptVersion;
import com.cmpp.business.script.service.ScriptDefService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 脚本定义接口(阶段7)。
 * <p>开发者: licx 2026-12。覆盖脚本 CRUD、版本快照/回滚、启停、旧 cmpp_script 元数据导入。
 * 登录即可访问; 按钮级权限点 script:def:* 已在菜单种子注册, 可按需在网关/注解层强制。</p>
 *
 * @author licx
 */
@Tag(name = "脚本定义(阶段7)")
@RestController
@RequestMapping("/api/v1/script/def")
@RequiredArgsConstructor
public class ScriptDefController {

    private final ScriptDefService scriptDefService;

    @Operation(summary = "脚本分页查询")
    @GetMapping("/page")
    public Result<PageResult<ScriptDef>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String scriptType,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String source) {
        return Result.ok(scriptDefService.page(pageNum, pageSize, keyword, scriptType, status, source));
    }

    @Operation(summary = "脚本详情(含源码)")
    @GetMapping("/{id}")
    public Result<ScriptDef> detail(@PathVariable Long id) {
        return Result.ok(scriptDefService.detail(id));
    }

    @Operation(summary = "新增/更新脚本(源码变化自动生成版本)")
    @PostMapping("/save")
    public Result<Long> save(@RequestBody ScriptDefSaveDTO dto) {
        Long uid = StpUtil.getLoginIdAsLong();
        return Result.ok("保存成功", scriptDefService.save(dto, uid));
    }

    @Operation(summary = "删除脚本")
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable Long id) {
        scriptDefService.remove(id);
        return Result.ok();
    }

    @Operation(summary = "脚本版本列表")
    @GetMapping("/{id}/versions")
    public Result<List<ScriptVersion>> versions(@PathVariable Long id) {
        return Result.ok(scriptDefService.versions(id));
    }

    @Operation(summary = "回滚到指定版本(生成新版本, 不覆盖历史)")
    @PostMapping("/{id}/rollback")
    public Result<Void> rollback(@PathVariable Long id,
                                 @RequestParam Integer versionNo,
                                 @RequestParam(required = false) String changeNote) {
        scriptDefService.rollback(id, versionNo, changeNote, StpUtil.getLoginIdAsLong());
        return Result.ok();
    }

    @Operation(summary = "启用/停用脚本")
    @PutMapping("/{id}/status")
    public Result<Void> toggleStatus(@PathVariable Long id, @RequestParam Integer status) {
        scriptDefService.toggleStatus(id, status);
        return Result.ok();
    }

    @Operation(summary = "导入旧 cmpp_script 元数据(幂等)")
    @PostMapping("/import-legacy")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> items = body == null
                ? List.of()
                : (List<Map<String, Object>>) body.getOrDefault("items", List.of());
        return Result.ok("导入完成", scriptDefService.importLegacyScripts(items));
    }
}
