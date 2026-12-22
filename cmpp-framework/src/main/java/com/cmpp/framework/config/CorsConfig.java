package com.cmpp.framework.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 全局跨域配置
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1 前后端分离开发允许 Vite 开发服务器(5173)跨域; 生产由 Nginx 同源代理, 此配置仍保留以便直连调试。
 * </p>
 * <p>
 * P0-B 生产加固(2026-12-22): 允许来源改为配置项 {@code cmpp.cors.allowed-origins}
 * (环境变量 CMPP_CORS_ALLOWED_ORIGINS, 逗号分隔)。
 * <ul>
 *   <li>默认 {@code *}: 本地 dev 宽松模式(allowedOriginPatterns 支持与 allowCredentials 共存);</li>
 *   <li>生产显式配置为精确来源(如 https://cmpp.example.com), 仅放行白名单;</li>
 *   <li>配置为空时不注册任何跨域映射(生产经 Nginx 同源访问, 无需 CORS)。</li>
 * </ul>
 * </p>
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    /** 允许的来源, 逗号分隔; 默认 * 仅用于本地开发 */
    @Value("${cmpp.cors.allowed-origins:*}")
    private String allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins == null || allowedOrigins.trim().isEmpty()) {
            // 生产同源部署: 不注册 CORS, 浏览器跨域请求默认被拦截
            return;
        }
        String[] origins = allowedOrigins.split(",");
        String[] trimmed = new String[origins.length];
        for (int i = 0; i < origins.length; i++) {
            trimmed[i] = origins[i].trim();
        }
        registry.addMapping("/**")
                // allowedOriginPatterns 允许 "*" 与 allowCredentials(true) 共存; 精确来源同样适用
                .allowedOriginPatterns(trimmed)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH")
                .allowedHeaders("*")
                .exposedHeaders("Authorization", "Content-Disposition")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
