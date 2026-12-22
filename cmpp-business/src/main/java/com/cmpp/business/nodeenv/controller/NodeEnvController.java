package com.cmpp.business.nodeenv.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.nodeenv.model.NodeEnvSnapshot;
import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.framework.datascope.DataScopeHelper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 节点物理环境运行时接口(阶段 10a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。对齐旧 NodeAction + NodeEnv:
 * 设计时管理端(system:node:list/edit)查看/编辑节点七段环境、刷新缓存、连接测试;
 * 运行时 {@code GET /api/v1/node-env/runtime} 登录即可, 节点授权由 DataScopeHelper 兜底
 * (普通用户显式越权返回 10003), 供旧 EnvPlugin 脚本与 FreeMarker {@code <@env>} 指令取值。
 * </p>
 */
@Tag(name = "阶段10a-节点物理环境")
@RestController
@RequestMapping("/api/v1/node-env")
@RequiredArgsConstructor
public class NodeEnvController {

    private final NodeEnvService nodeEnvService;
    private final DataScopeHelper dataScopeHelper;
    private final ObjectMapper objectMapper;

    @Operation(summary = "节点环境快照(七段结构化)")
    @GetMapping("/nodes/{nodeId}/snapshot")
    @SaCheckPermission("system:node:list")
    public Result<NodeEnvSnapshot> snapshot(@PathVariable Long nodeId) {
        return Result.ok(nodeEnvService.getSnapshot(nodeId));
    }

    @Operation(summary = "节点环境变量列表")
    @GetMapping("/nodes/{nodeId}/env")
    @SaCheckPermission("system:node:list")
    public Result<List<Map<String, Object>>> listEnv(@PathVariable Long nodeId) {
        return Result.ok(nodeEnvService.listEnv(nodeId));
    }

    @Operation(summary = "批量保存节点环境变量(可视化表格)")
    @PutMapping("/nodes/{nodeId}/env")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点环境变量批量保存", businessType = OperLogType.UPDATE)
    public Result<Void> saveEnv(@PathVariable Long nodeId, @RequestBody Map<String, Object> body) {
        Object raw = body == null ? null : body.get("env");
        List<Map<String, Object>> env = raw == null
                ? new ArrayList<>()
                : objectMapper.convertValue(raw, new TypeReference<List<Map<String, Object>>>() {
                });
        nodeEnvService.saveEnvBatch(nodeId, env);
        return Result.ok();
    }

    @Operation(summary = "新增/更新单个环境变量(对齐旧 NodeEnv.setEnv)")
    @PostMapping("/nodes/{nodeId}/env/item")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点环境变量写入", businessType = OperLogType.UPDATE)
    public Result<Void> setItem(@PathVariable Long nodeId, @RequestBody Map<String, Object> body) {
        String key = body == null ? null : String.valueOf(body.get("key"));
        String value = body == null || body.get("value") == null ? "" : String.valueOf(body.get("value"));
        String desc = body == null || body.get("desc") == null ? "" : String.valueOf(body.get("desc"));
        nodeEnvService.setEnv(nodeId, key, value, desc);
        return Result.ok();
    }

    @Operation(summary = "删除指定环境变量")
    @DeleteMapping("/nodes/{nodeId}/env/item")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点环境变量删除", businessType = OperLogType.DELETE)
    public Result<Void> deleteItem(@PathVariable Long nodeId, @RequestParam String key) {
        nodeEnvService.deleteEnvItem(nodeId, key);
        return Result.ok();
    }

    @Operation(summary = "刷新全部节点环境缓存(对齐旧 NodeEnv.refresh)")
    @PostMapping("/nodes/{nodeId}/refresh")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点环境缓存刷新", businessType = OperLogType.UPDATE)
    public Result<Void> refresh(@PathVariable Long nodeId) {
        nodeEnvService.refresh();
        return Result.ok();
    }

    @Operation(summary = "节点物理连接测试(master/slave/publicSearch/privateSearch/nosql/remote)")
    @PostMapping("/nodes/{nodeId}/test-connection")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点连接测试", businessType = OperLogType.OTHER)
    public Result<Map<String, Object>> testConnection(@PathVariable Long nodeId, @RequestParam String segment) {
        return Result.ok(nodeEnvService.testConnection(nodeId, segment));
    }

    @Operation(summary = "运行时按节点+key取环境变量(登录即可, 节点授权兜底)")
    @GetMapping("/runtime")
    public Result<Map<String, Object>> runtime(@RequestParam Long nodeId, @RequestParam String key) {
        Long resolved = nodeEnvService.resolveNodeId(nodeId);
        if (resolved == null) {
            throw new IllegalArgumentException("节点不存在: " + nodeId);
        }
        // 安全底线: 普通用户显式访问未授权节点直接 10003(admin 放行)
        dataScopeHelper.checkNodeAccessible(resolved);
        String value = nodeEnvService.getEnvValue(nodeId, key);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodeId", resolved);
        data.put("key", key);
        data.put("value", value);
        return Result.ok(data);
    }
}
