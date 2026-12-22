package com.cmpp.business.workflow.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.workflow.entity.WfPluginStatus;
import com.cmpp.business.workflow.service.WfPluginRuntimeService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 工作流插件运行状态接口 (阶段14d)。
 * <p>
 * 开发者: licx 2026-12。对齐旧 WorkflowStatusAction#queryPluginStatus 与
 * PluginStatusMapper#getPluginStatus 的只读查询形态, 并补充分页/反查/手动试跑。
 * 权限复用 workflow:instance:list(admin 超管绕过); 如需独立插件审计权限可后续加菜单种子。
 *
 * @author licx
 */
@Tag(name = "工作流插件运行状态(阶段14d)")
@RestController
@RequestMapping("/api/v1/workflow/plugin-status")
@RequiredArgsConstructor
public class WfPluginStatusController {

    private final WfPluginRuntimeService pluginRuntimeService;

    @Operation(summary = "插件状态分页(管理视图)")
    @GetMapping("/page")
    @SaCheckPermission("workflow:instance:list")
    public Result<PageResult<WfPluginStatus>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                   @RequestParam(defaultValue = "10") long pageSize,
                                                   @RequestParam(required = false) String processInstanceId,
                                                   @RequestParam(required = false) Long nodeId,
                                                   @RequestParam(required = false) Integer status,
                                                   @RequestParam(required = false) String pluginCode) {
        return Result.ok(pluginRuntimeService.page(pageNum, pageSize, processInstanceId, nodeId, status, pluginCode));
    }

    @Operation(summary = "按流程实例查插件状态(保真旧 getPluginStatus)")
    @GetMapping("/instance/{instanceId}")
    @SaCheckPermission("workflow:instance:list")
    public Result<List<WfPluginStatus>> byInstance(@PathVariable String instanceId) {
        return Result.ok(pluginRuntimeService.listByInstance(instanceId));
    }

    @Operation(summary = "按 节点+表单+业务键(articleId) 反查插件状态(旧 queryPluginStatus 形态)")
    @GetMapping("/resolve")
    @SaCheckPermission("workflow:instance:list")
    public Result<List<WfPluginStatus>> resolve(@RequestParam(required = false) Long nodeId,
                                                 @RequestParam(required = false) Long formId,
                                                 @RequestParam(required = false) String articleId) {
        return Result.ok(pluginRuntimeService.resolveByNodeFormArticle(nodeId, formId, articleId));
    }

    @Operation(summary = "手动试跑脚本条件(不依赖流程实例, 写一条审计状态)")
    @PostMapping("/test-run")
    @SaCheckPermission("workflow:instance:list")
    public Result<Map<String, Object>> testRun(@RequestBody Map<String, Object> body) {
        String scriptCode = body.get("scriptCode") == null ? null : String.valueOf(body.get("scriptCode"));
        String mode = body.get("mode") == null ? "CONDITION" : String.valueOf(body.get("mode"));
        @SuppressWarnings("unchecked")
        Map<String, Object> params = body.get("params") instanceof Map
                ? (Map<String, Object>) body.get("params") : Map.of();
        return Result.ok("试跑完成", pluginRuntimeService.testRun(scriptCode, mode, params));
    }
}
