package com.cmpp.business.openapi.controller;

import com.cmpp.business.openapi.service.OpenApiRuntimeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 开放接口运行时(阶段 9b-3, 公开匿名/可选登录)。
 * <p>两类入口:</p>
 * <ul>
 *   <li>新 REST: /api/v1/open/runtime/{id} (id 为新雪花主键, 也兼容旧 oldId);</li>
 *   <li>旧 URL 兼容: /runtime/interface_{oldId}.jhtml 与 /runtime/if_{oldId}.jhtml
 *       (对齐旧 struts interface_* / if_* 通配与 InterfaceInterceptor 的 ID 解析;
 *        URI 含 _debug_ 或 query debug=true 时走调试模式)。</li>
 * </ul>
 * 路径已在 SaTokenConfig 放行, req_login=1 的鉴权在 OpenApiRuntimeService 内完成。
 *
 * @author licx
 */
@Slf4j
@Tag(name = "开放接口运行时(9b-3)")
@RestController
@RequiredArgsConstructor
public class OpenApiRuntimeController {

    private final OpenApiRuntimeService runtimeService;

    /** 旧 URL 中提取接口 ID: interface_750829.jhtml / if_750829.jhtml / interface_debug_750829.jhtml */
    private static final Pattern OLD_ID_PATTERN = Pattern.compile("(?:interface|if)_(?:debug_)?(\\d+)");

    @Operation(summary = "开放接口标准运行时入口(GET/POST)")
    @RequestMapping(value = "/api/v1/open/runtime/{id}", method = {RequestMethod.GET, RequestMethod.POST})
    public void invokeStandard(@org.springframework.web.bind.annotation.PathVariable Long id,
                               HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        boolean debug = "true".equalsIgnoreCase(request.getParameter("debug"))
                || "1".equals(request.getParameter("debug"));
        writeResponse(runtimeService.invoke(id, request, debug), response);
    }

    @Operation(summary = "旧 URL 兼容运行时入口 /runtime/interface_{oldId}.jhtml")
    @RequestMapping(value = "/runtime/**", method = {RequestMethod.GET, RequestMethod.POST})
    public void invokeLegacy(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        String uri = request.getRequestURI();
        Matcher m = OLD_ID_PATTERN.matcher(uri);
        Long oldId = null;
        if (m.find()) {
            oldId = Long.parseLong(m.group(1));
        }
        boolean debug = uri.contains("_debug_")
                || "true".equalsIgnoreCase(request.getParameter("debug"))
                || "1".equals(request.getParameter("debug"));
        if (oldId == null) {
            response.setStatus(404);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":404,\"message\":\"无法从 URL 解析接口 ID, 期望 /runtime/interface_{id}.jhtml\"}");
            return;
        }
        writeResponse(runtimeService.invoke(oldId, request, debug), response);
    }

    private void writeResponse(OpenApiRuntimeService.RuntimeResult result, HttpServletResponse response) throws java.io.IOException {
        response.setStatus(result.statusCode);
        response.setContentType(result.contentType);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(result.body == null ? "" : result.body);
    }
}
