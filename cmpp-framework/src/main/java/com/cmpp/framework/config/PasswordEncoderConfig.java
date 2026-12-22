package com.cmpp.framework.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码编码器配置
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 仅使用 spring-security-crypto 的 BCrypt, 不引入 Spring Security 过滤器链;
 * 认证鉴权统一由 Sa-Token 完成。旧库 16 位哈希迁移期在 cmpp-migration 中做兼容校验。
 */
@Configuration
public class PasswordEncoderConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // strength=10, 与 Spring Security 默认一致
        return new BCryptPasswordEncoder();
    }
}
