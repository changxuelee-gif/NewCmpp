package com.cmpp.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录请求
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
public class LoginDTO {

    /** 登录账号 */
    @NotBlank(message = "用户名不能为空")
    private String username;

    /** 登录密码(明文经 HTTPS 传输, 服务端 BCrypt 校验) */
    @NotBlank(message = "密码不能为空")
    private String password;

    /** 验证码 key(由 /auth/captcha 返回) */
    private String captchaKey;

    /** 用户输入的验证码 */
    private String captchaCode;
}
