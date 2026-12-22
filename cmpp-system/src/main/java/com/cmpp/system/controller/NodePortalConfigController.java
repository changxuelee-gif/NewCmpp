package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.framework.node.NodeContextHolder;
import com.cmpp.system.entity.NodePortalConfig;
import com.cmpp.system.service.NodePortalConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 节点运行时门户配置(设计时编辑 + 运行时门户读取) —— 阶段9b-6
 * <p>
 * 开发者: licx 2026-12 全新重构
 * </p>
 * <p>
 * 对齐旧 RuntimeMgrAction: 运行时菜单 sysMenu 与 runtimeConfig(welcomeUrl/headInject/bodyInject/changelog)。
 * 运行时读取 /api/v1/portal/config 仅需登录(业务人员); 设计时保存 /api/v1/system/node-portal 需 system:node:edit。
 * </p>
 */
@Tag(name = "系统管理-节点运行时门户配置")
@RestController
@RequiredArgsConstructor
public class NodePortalConfigController {

    private final NodePortalConfigService portalConfigService;

    @Operation(summary = "运行时门户读取当前节点配置(登录即可, 供 PortalLayout)")
    @GetMapping("/api/v1/portal/config")
    public Result<NodePortalConfig> portalConfig(@RequestParam(required = false) Long nodeId) {
        Long target = nodeId != null
                ? nodeId
                : NodeContextHolder.getNodeIdOrDefault(CommonConstants.DEFAULT_NODE_ID);
        return Result.ok(portalConfigService.getByNodeId(target));
    }

    @Operation(summary = "设计时读取指定节点门户配置(编辑回显)")
    @GetMapping("/api/v1/system/node-portal/{nodeId}")
    public Result<NodePortalConfig> detail(@PathVariable Long nodeId) {
        return Result.ok(portalConfigService.getByNodeId(nodeId));
    }

    @Operation(summary = "设计时保存节点门户配置(运行时菜单/欢迎页/注入/更新日志)")
    @PutMapping("/api/v1/system/node-portal")
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "节点运行时门户配置", businessType = OperLogType.UPDATE)
    public Result<NodePortalConfig> save(@RequestBody NodePortalConfig config) {
        return Result.ok(portalConfigService.saveByNode(config));
    }
}
