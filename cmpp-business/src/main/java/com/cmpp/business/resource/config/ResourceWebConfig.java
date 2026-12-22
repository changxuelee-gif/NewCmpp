package com.cmpp.business.resource.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

/**
 * 本地上传文件静态资源映射
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 把 /upload/** 映射到 ${cmpp.upload.dir} 磁盘目录, 使上传文件可通过 HTTP 直接访问。
 * 生产环境建议由 Nginx 直接托管 /upload 目录或使用 MinIO/OSS, 此处仅用于开发与单机部署。
 */
@Configuration
public class ResourceWebConfig implements WebMvcConfigurer {

    @Value("${cmpp.upload.dir:./data/upload}")
    private String uploadDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Paths.get(uploadDir).toAbsolutePath().toString().replace('\\', '/');
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/upload/**")
                .addResourceLocations("file:" + location);
    }
}
