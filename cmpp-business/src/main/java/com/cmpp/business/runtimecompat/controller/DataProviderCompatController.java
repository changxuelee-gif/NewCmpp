package com.cmpp.business.runtimecompat.controller;

import com.cmpp.business.runtimecompat.dto.DataProviderQuery;
import com.cmpp.business.runtimecompat.service.DataProviderCompatService;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * 旧 DataProviderAction 兼容控制器(阶段14b)。
 *
 * <p>两类入口:</p>
 * <ul>
 *   <li>新 REST(登录): {@code POST /api/v1/runtime/data-provider/query}、{@code GET /get-by-id};</li>
 *   <li>旧 URL 兼容(匿名, 对齐旧 noAuthorityStack): {@code /runtime/dataProvider.jhtml}(execute)、
 *       {@code /runtime/dataProvider!getDataById.jhtml}(getDataById), 保留 callback/ext JSONP。</li>
 * </ul>
 * <p>旧 jhtml 路径已在 SaTokenConfig 的 /runtime/** 放行; 安全加固在 DataProviderCompatService 内完成。</p>
 *
 * @author licx
 */
@Slf4j
@Tag(name = "DataProvider通用数据查询兼容(14b保真旧DataProviderAction)")
@RestController
@RequiredArgsConstructor
public class DataProviderCompatController {

    private final DataProviderCompatService dataProviderService;
    /** 注入 Spring 已配置 JavaTimeModule 的 ObjectMapper(支持 LocalDateTime 序列化) */
    private final ObjectMapper objectMapper;
    /** 合法 JSONP 回调名, 防 callback 参数注入 */
    private static final Pattern CALLBACK_OK = Pattern.compile("^[A-Za-z_$][A-Za-z0-9_$]{0,63}$");

    // ============================ 新 REST(登录) ============================

    @Operation(summary = "DataProvider 通用查询(新 REST, 登录)")
    @PostMapping("/api/v1/runtime/data-provider/query")
    public Result<Map<String, Object>> query(@RequestBody DataProviderQuery query, HttpServletRequest request) {
        return Result.ok(dataProviderService.query(query, clientIp(request)));
    }

    @Operation(summary = "DataProvider 按 ID 查单条(新 REST, 登录)")
    @GetMapping("/api/v1/runtime/data-provider/get-by-id")
    public Result<Map<String, Object>> getById(DataProviderQuery query, HttpServletRequest request) {
        return Result.ok(dataProviderService.getById(query, clientIp(request)));
    }

    // ============================ 旧 jhtml 兼容(匿名) ============================

    @Operation(summary = "旧 URL 兼容 /runtime/dataProvider.jhtml(execute)")
    @RequestMapping(value = "/runtime/dataProvider.jhtml", method = {RequestMethod.GET, RequestMethod.POST})
    public void legacyExecute(DataProviderQuery query, HttpServletRequest request, HttpServletResponse response) {
        try {
            Map<String, Object> data = dataProviderService.query(query, clientIp(request));
            writeJsonp(response, query.getCallback(), query.getExt(), objectMapper.writeValueAsString(data));
        } catch (Exception e) {
            writeError(response, query.getCallback(), e);
        }
    }

    @Operation(summary = "旧 URL 兼容 /runtime/dataProvider!getDataById.jhtml")
    @RequestMapping(value = "/runtime/dataProvider!getDataById.jhtml", method = {RequestMethod.GET, RequestMethod.POST})
    public void legacyGetById(DataProviderQuery query, HttpServletRequest request, HttpServletResponse response) {
        try {
            Map<String, Object> data = dataProviderService.getById(query, clientIp(request));
            writeJsonp(response, query.getCallback(), query.getExt(), objectMapper.writeValueAsString(data));
        } catch (Exception e) {
            writeError(response, query.getCallback(), e);
        }
    }

    // ============================ 工具 ============================

    private void writeJsonp(HttpServletResponse response, String callback, String ext, String json) throws java.io.IOException {
        boolean jsonp = callback != null && CALLBACK_OK.matcher(callback).matches();
        response.setCharacterEncoding("UTF-8");
        if (jsonp) {
            response.setContentType("application/javascript;charset=UTF-8");
            StringBuilder sb = new StringBuilder(callback).append('(').append(json);
            // ext 为旧系统 JSONP 第二参数原文(如 32,'dd'), 仅在合法 callback 下拼接, 长度受限
            if (ext != null && !ext.isBlank() && ext.length() <= 200) {
                sb.append(',').append(ext);
            }
            sb.append(')');
            response.getWriter().write(sb.toString());
        } else {
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(json);
        }
    }

    private void writeError(HttpServletResponse response, String callback, Exception e) {
        try {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            String msg = e.getMessage() == null ? "查询失败" : e.getMessage();
            String json = "{\"code\":90001,\"message\":" + objectMapper.writeValueAsString(msg) + "}";
            writeJsonp(response, callback, null, json);
        } catch (Exception ignore) {
            // 响应已提交等极端情况忽略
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
