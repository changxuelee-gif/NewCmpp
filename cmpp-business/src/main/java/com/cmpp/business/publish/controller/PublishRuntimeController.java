package com.cmpp.business.publish.controller;

import com.cmpp.business.publish.engine.PublishRenderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 动态发布前台运行时(阶段8, 匿名访问)。
 * <p>开发者: licx 2026-12。SaTokenConfig 已放行 /p/** 与 /portal/**。
 * <ul>
 *   <li>GET /p/{pageCode}: 按页面业务编码渲染(新系统主入口, 前端预览/对外链接);</li>
 *   <li>GET /portal/render?path=/fm/read/...html: 按旧 cmpp_dynamicpage.url 精确匹配渲染(旧 URL 兼容)。</li>
 * </ul>
 * 渲染管线见 {@link PublishRenderService}; 独立发布服务拆分留阶段10。</p>
 *
 * @author licx
 */
@Tag(name = "动态发布-前台运行时(匿名)")
@RestController
public class PublishRuntimeController {

    private final PublishRenderService renderService;

    public PublishRuntimeController(PublishRenderService renderService) {
        this.renderService = renderService;
    }

    @Operation(summary = "按页面编码渲染(匿名)")
    @GetMapping(value = "/p/{code}", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> pageByCode(@PathVariable String code,
                                             @RequestParam Map<String, String> params,
                                             HttpServletRequest request) {
        PublishRenderService.RenderResult r = renderService.renderByCode(code, params, request);
        return ResponseEntity.status(r.statusCode)
                .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                .body(r.html);
    }

    @Operation(summary = "按旧 URL 路径渲染(匿名, 兼容旧 dynamicPage.url)")
    @GetMapping(value = "/portal/render", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> pageByPath(@RequestParam(required = false) String path,
                                              @RequestParam Map<String, String> allParams,
                                              HttpServletRequest request) {
        Map<String, String> params = new LinkedHashMap<>(allParams);
        params.remove("path");
        PublishRenderService.RenderResult r = renderService.renderByPath(path, params, request);
        return ResponseEntity.status(r.statusCode)
                .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                .body(r.html);
    }
}
