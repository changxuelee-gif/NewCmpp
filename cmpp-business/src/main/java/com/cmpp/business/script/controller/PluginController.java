package com.cmpp.business.script.controller;

import com.cmpp.business.script.entity.PluginDef;
import com.cmpp.business.script.service.PluginService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 插件中心接口(阶段7): 内置插件文档 + 旧工作流插件配置归档。
 *
 * @author licx
 */
@Tag(name = "脚本插件中心(阶段7)")
@RestController
@RequestMapping("/api/v1/script/plugin")
@RequiredArgsConstructor
public class PluginController {

    private final PluginService pluginService;

    @Operation(summary = "内置插件及方法文档")
    @GetMapping("/builtin")
    public Result<List<Map<String, Object>>> builtin() {
        return Result.ok(pluginService.builtinDocs());
    }

    @Operation(summary = "旧工作流插件配置归档分页(cmpp_wf_plugin_def)")
    @GetMapping("/legacy/page")
    public Result<PageResult<PluginDef>> legacyPage(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Integer pluginType,
            @RequestParam(required = false) Integer nodeId,
            @RequestParam(required = false) String keyword) {
        return Result.ok(pluginService.legacyPage(pageNum, pageSize, pluginType, nodeId, keyword));
    }

    @Operation(summary = "导入旧 cmpp_wf_plugin_def(幂等)")
    @PostMapping("/legacy/import")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> items = body == null
                ? List.of()
                : (List<Map<String, Object>>) body.getOrDefault("items", List.of());
        return Result.ok("导入完成", pluginService.importLegacyPlugins(items));
    }
}
