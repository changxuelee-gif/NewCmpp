package com.cmpp.framework.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j(OpenAPI3) 文档配置
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 启动后访问: http://host:8080/doc.html
 * 文档中的 Bearer 认证用于在调试接口时携带 Sa-Token 登录令牌(登录接口返回 tokenValue)。
 */
@Configuration
public class Knife4jConfig {

    @Bean
    public OpenAPI cmppOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("CMPP 内容管理与动态发布平台 - 重构 API")
                        .version("1.0.0-SNAPSHOT")
                        .description("脱离旧 com.ifeng/com.phtv 代码的全新重构后端, 阶段1 覆盖认证权限/多频道/表单/内容/资源/发布基础闭环。开发者 licx 2026-12。")
                        .contact(new Contact().name("licx").email("licx@ifeng.com")))
                .components(new Components().addSecuritySchemes("Bearer",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("Sa-Token")
                                .in(SecurityScheme.In.HEADER)
                                .name("Authorization")))
                .addSecurityItem(new SecurityRequirement().addList("Bearer"));
    }
}
