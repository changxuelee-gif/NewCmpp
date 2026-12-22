package com.cmpp.business.runtimecompat.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.business.runtimecompat.dto.ProxyResult;
import com.cmpp.business.runtimecompat.entity.ProxyConfig;
import com.cmpp.business.runtimecompat.service.ProxyCompatService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 旧 ProxyAction 安全重建控制器(阶段14b)。
 *
 * <p>管理端(登录 + open:interface:* 权限): {@code /api/v1/open/proxy-config} CRUD + 在线测试。</p>
 * <p>新 REST 执行(登录): {@code POST /api/v1/runtime/proxy/execute}。</p>
 * <p>旧 jhtml 兼容(/runtime/** 匿名放行, 服务内按 allowAnonymous 判定):</p>
 * <ul>
 *   <li>{@code /runtime/proxy.jhtml} → execute(GET 透传除 url 外 query);</li>
 *   <li>{@code /runtime/proxy!sendGet.jhtml} → sendGet(params JSON 转 query);</li>
 *   <li>{@code /runtime/proxy!sendPost.jhtml} → sendPost(表单 POST);</li>
 *   <li>{@code /runtime/proxy!image.jhtml} → image(二进制透传 + CORS)。</li>
 * </ul>
 *
 * @author licx
 */
@Slf4j
@Tag(name = "服务端代理安全重建(14b保真旧ProxyAction)")
@RestController
@RequiredArgsConstructor
public class ProxyCompatController {

    private final ProxyCompatService proxyService;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // ============================ 管理端 CRUD ============================

    @Operation(summary = "代理配置分页")
    @GetMapping("/api/v1/open/proxy-config/page")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<PageResult<ProxyConfig>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "10") long pageSize,
                                                 @RequestParam(required = false) Long nodeId,
                                                 @RequestParam(required = false) String keyword) {
        return Result.ok(proxyService.page(pageNum, pageSize, nodeId, keyword));
    }

    @Operation(summary = "代理配置详情")
    @GetMapping("/api/v1/open/proxy-config/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<ProxyConfig> detail(@PathVariable Long id) {
        return Result.ok(proxyService.detail(id));
    }

    @Operation(summary = "新建代理配置")
    @PostMapping("/api/v1/open/proxy-config")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:add")
    public Result<Long> create(@RequestBody ProxyConfig body) {
        return Result.ok(proxyService.create(body));
    }

    @Operation(summary = "更新代理配置")
    @PutMapping("/api/v1/open/proxy-config/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<Void> update(@PathVariable Long id, @RequestBody ProxyConfig body) {
        proxyService.update(id, body);
        return Result.ok();
    }

    @Operation(summary = "删除代理配置")
    @DeleteMapping("/api/v1/open/proxy-config/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:remove")
    public Result<Void> delete(@PathVariable Long id) {
        proxyService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "代理配置在线测试")
    @PostMapping("/api/v1/open/proxy-config/{id}/test")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<ProxyResult> test(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return Result.ok(proxyService.test(id, body.get("url"), body.getOrDefault("method", "GET")));
    }

    @Operation(summary = "代理调用审计分页")
    @GetMapping("/api/v1/open/proxy-config/call-logs/page")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<PageResult<com.cmpp.business.runtimecompat.entity.ProxyCallLog>> callLogs(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "100") long pageSize,
            @RequestParam(required = false) Long nodeId,
            @RequestParam(required = false) String result) {
        return Result.ok(proxyService.callLogPage(pageNum, pageSize, nodeId, result));
    }

    // ============================ 新 REST 执行(登录) ============================

    @Operation(summary = "代理转发执行(新 REST, 登录)")
    @PostMapping("/api/v1/runtime/proxy/execute")
    public Result<ProxyResult> execute(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        Long nodeId = parseLong(body.get("nodeId"));
        String url = body.get("url") == null ? null : String.valueOf(body.get("url"));
        String method = body.get("method") == null ? "GET" : String.valueOf(body.get("method"));
        String paramsJson = body.get("paramsJson") == null ? null : String.valueOf(body.get("paramsJson"));
        Map<String, String[]> params = new HashMap<>();
        Object p = body.get("params");
        if (p instanceof Map<?, ?> pm) {
            for (Map.Entry<?, ?> e : pm.entrySet()) {
                if (e.getValue() != null) {
                    params.put(String.valueOf(e.getKey()), new String[]{String.valueOf(e.getValue())});
                }
            }
        }
        return Result.ok(proxyService.forward(nodeId, url, method, params, paramsJson, clientIp(request)));
    }

    // ============================ 旧 jhtml 兼容(匿名, 服务内鉴权) ============================

    @Operation(summary = "旧 URL /runtime/proxy.jhtml(execute GET)")
    @RequestMapping(value = "/runtime/proxy.jhtml", method = {RequestMethod.GET, RequestMethod.POST})
    public void legacyExecute(HttpServletRequest request, HttpServletResponse response) {
        Long nodeId = parseLong(request.getParameter("nodeId"));
        if (!ensureAnonymous(nodeId, request, response)) {
            return;
        }
        ProxyResult r = proxyService.forward(nodeId, request.getParameter("url"), "GET",
                request.getParameterMap(), null, clientIp(request));
        writeProxy(response, r, false);
    }

    @Operation(summary = "旧 URL /runtime/proxy!sendGet.jhtml")
    @RequestMapping(value = "/runtime/proxy!sendGet.jhtml", method = {RequestMethod.GET, RequestMethod.POST})
    public void legacySendGet(HttpServletRequest request, HttpServletResponse response) {
        Long nodeId = parseLong(request.getParameter("nodeId"));
        if (!ensureAnonymous(nodeId, request, response)) {
            return;
        }
        ProxyResult r = proxyService.forward(nodeId, request.getParameter("url"), "GET",
                null, request.getParameter("params"), clientIp(request));
        writeProxy(response, r, false);
    }

    @Operation(summary = "旧 URL /runtime/proxy!sendPost.jhtml")
    @RequestMapping(value = "/runtime/proxy!sendPost.jhtml", method = {RequestMethod.GET, RequestMethod.POST})
    public void legacySendPost(HttpServletRequest request, HttpServletResponse response) {
        Long nodeId = parseLong(request.getParameter("nodeId"));
        if (!ensureAnonymous(nodeId, request, response)) {
            return;
        }
        ProxyResult r = proxyService.forward(nodeId, request.getParameter("url"), "POST",
                request.getParameterMap(), null, clientIp(request));
        writeProxy(response, r, false);
    }

    @Operation(summary = "旧 URL /runtime/proxy!image.jhtml(二进制透传)")
    @RequestMapping(value = "/runtime/proxy!image.jhtml", method = {RequestMethod.GET, RequestMethod.POST})
    public void legacyImage(HttpServletRequest request, HttpServletResponse response) {
        Long nodeId = parseLong(request.getParameter("nodeId"));
        if (!ensureAnonymous(nodeId, request, response)) {
            return;
        }
        ProxyResult r = proxyService.forward(nodeId, request.getParameter("url"), "GET",
                request.getParameterMap(), null, clientIp(request));
        writeProxy(response, r, true);
    }

    // ============================ 工具 ============================

    /** 旧 jhtml 匿名鉴权: 配置启用且不允许匿名时, 未登录返回 401 */
    private boolean ensureAnonymous(Long nodeId, HttpServletRequest request, HttpServletResponse response) {
        ProxyConfig cfg = proxyService.getConfig(nodeId);
        boolean enabled = cfg.getEnabled() != null && cfg.getEnabled() == 1;
        boolean allowAnonymous = cfg.getAllowAnonymous() != null && cfg.getAllowAnonymous() == 1;
        if (enabled && !allowAnonymous && !StpUtil.isLogin()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            try {
                response.getWriter().write("{\"code\":10001,\"message\":\"代理已启用但需登录访问\"}");
            } catch (Exception ignore) {
            }
            return false;
        }
        return true;
    }

    private void writeProxy(HttpServletResponse response, ProxyResult r, boolean image) {
        try {
            if ("BLOCK".equals(r.getResult())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":403,\"message\":"
                        + MAPPER.writeValueAsString(r.getBlockedReason()) + "}");
                return;
            }
            if ("FAIL".equals(r.getResult())) {
                response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":502,\"message\":"
                        + MAPPER.writeValueAsString(r.getBlockedReason()) + "}");
                return;
            }
            response.setStatus(r.getStatusCode() > 0 ? r.getStatusCode() : 200);
            if (r.getContentType() != null) {
                response.setContentType(r.getContentType());
            }
            if (image) {
                response.setHeader("Access-Control-Allow-Origin", "*");
            }
            if (r.getBody() != null) {
                response.getOutputStream().write(r.getBody());
                response.getOutputStream().flush();
            }
        } catch (Exception e) {
            log.warn("[阶段14b] 代理响应写出失败: {}", e.getMessage());
        }
    }

    private Long parseLong(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        String xri = request.getHeader("X-Real-IP");
        if (xri != null && !xri.isBlank()) {
            return xri.trim();
        }
        return request.getRemoteAddr();
    }
}
