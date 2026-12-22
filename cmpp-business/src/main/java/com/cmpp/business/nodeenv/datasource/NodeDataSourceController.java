package com.cmpp.business.nodeenv.datasource;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.framework.datascope.DataScopeHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 节点动态数据源管理接口(阶段 10c)。
 * <p>
 * 开发者: licx 2026-12 全新重构。设计时管理端(system:node:list/edit)查看节点 master/slave 池状态、
 * 预热/关闭/刷新/池化测试、灰度开关与白名单; 节点访问授权由 {@link DataScopeHelper} 兜底(越权 10003)。
 * 默认总开关关闭, 不影响中心库与既有业务链路。
 * </p>
 */
@Tag(name = "阶段10c-节点动态数据源")
@RestController
@RequestMapping("/api/v1/node-datasource")
@RequiredArgsConstructor
public class NodeDataSourceController {

    private final NodeDataSourceManager manager;
    private final NodeDataSourceRouter router;
    private final NodeEnvService nodeEnvService;
    private final DataScopeHelper dataScopeHelper;

    @Operation(summary = "节点数据源配置(开关/白名单/池参数)")
    @GetMapping("/config")
    @SaCheckPermission("system:node:list")
    public Result<Map<String, Object>> config() {
        return Result.ok(manager.configView());
    }

    @Operation(summary = "更新节点数据源配置(当前实例内存灰度, 重启回默认)")
    @PutMapping("/config")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点动态数据源配置更新", businessType = OperLogType.UPDATE)
    public Result<Map<String, Object>> updateConfig(@RequestBody Map<String, Object> body) {
        Boolean enabled = body == null ? null : asBool(body.get("enabled"));
        Boolean routingEnabled = body == null ? null : asBool(body.get("routingEnabled"));
        List<String> allowed = null;
        if (body != null && body.get("allowedNodeIds") instanceof List<?> list) {
            allowed = new ArrayList<>();
            for (Object o : list) {
                if (o != null) {
                    allowed.add(o.toString());
                }
            }
        }
        return Result.ok(manager.updateConfig(enabled, routingEnabled, allowed));
    }

    @Operation(summary = "节点 master/slave 数据源状态与池指标")
    @GetMapping("/nodes/{nodeId}/status")
    @SaCheckPermission("system:node:list")
    public Result<Map<String, Object>> status(@PathVariable Long nodeId) {
        checkNode(nodeId);
        return Result.ok(manager.status(nodeId));
    }

    @Operation(summary = "预热/重建节点段连接池(master/slave)")
    @PostMapping("/nodes/{nodeId}/pools/{segment}/init")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点数据源池预热", businessType = OperLogType.OTHER)
    public Result<Map<String, Object>> init(@PathVariable Long nodeId, @PathVariable String segment) {
        checkNode(nodeId);
        try {
            return Result.ok(manager.initPool(nodeId, segment));
        } catch (Exception e) {
            return Result.fail(e.getMessage());
        }
    }

    @Operation(summary = "关闭节点段连接池")
    @PostMapping("/nodes/{nodeId}/pools/{segment}/close")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点数据源池关闭", businessType = OperLogType.OTHER)
    public Result<Void> close(@PathVariable Long nodeId, @PathVariable String segment) {
        checkNode(nodeId);
        manager.closePool(nodeId, segment);
        return Result.ok();
    }

    @Operation(summary = "刷新节点全部连接池")
    @PostMapping("/nodes/{nodeId}/pools/refresh")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点数据源池刷新", businessType = OperLogType.UPDATE)
    public Result<Void> refresh(@PathVariable Long nodeId) {
        checkNode(nodeId);
        manager.refreshNode(nodeId);
        return Result.ok();
    }

    @Operation(summary = "节点段连接池化测试(SELECT 1)")
    @PostMapping("/nodes/{nodeId}/pools/{segment}/test")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点数据源池化测试", businessType = OperLogType.OTHER)
    public Result<Map<String, Object>> test(@PathVariable Long nodeId, @PathVariable String segment) {
        checkNode(nodeId);
        return Result.ok(manager.testPool(nodeId, segment));
    }

    @Operation(summary = "节点段连接池指标")
    @GetMapping("/nodes/{nodeId}/pools/{segment}/metrics")
    @SaCheckPermission("system:node:list")
    public Result<Map<String, Object>> metrics(@PathVariable Long nodeId, @PathVariable String segment) {
        checkNode(nodeId);
        return Result.ok(manager.metrics(nodeId, segment));
    }

    @Operation(summary = "节点库只读查询(受控, 走 master/slave 显式路由)")
    @PostMapping("/nodes/{nodeId}/query")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点数据源只读查询", businessType = OperLogType.OTHER)
    public Result<List<Map<String, Object>>> query(@PathVariable Long nodeId, @RequestBody Map<String, Object> body) {
        checkNode(nodeId);
        String sql = body == null ? null : String.valueOf(body.get("sql"));
        boolean readOnly = body != null && Boolean.TRUE.equals(asBool(body.get("readOnly")));
        List<Object> args = new ArrayList<>();
        if (body != null && body.get("args") instanceof List<?> list) {
            args.addAll(list);
        }
        try {
            return Result.ok(router.query(nodeId, readOnly, sql, args));
        } catch (Exception e) {
            return Result.fail(e.getMessage());
        }
    }

    /** 节点授权兜底: admin 放行, 普通用户显式越权返回 10003。 */
    private void checkNode(Long nodeId) {
        Long resolved = nodeEnvService.resolveNodeId(nodeId);
        if (resolved == null) {
            throw new IllegalArgumentException("节点不存在: " + nodeId);
        }
        dataScopeHelper.checkNodeAccessible(resolved);
    }

    private Boolean asBool(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        return Boolean.parseBoolean(v.toString());
    }
}
