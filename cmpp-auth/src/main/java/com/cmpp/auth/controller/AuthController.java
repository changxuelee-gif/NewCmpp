package com.cmpp.auth.controller;

import com.cmpp.auth.dto.CaptchaVO;
import com.cmpp.auth.dto.ChangePasswordDTO;
import com.cmpp.auth.dto.LoginDTO;
import com.cmpp.auth.dto.LoginVO;
import com.cmpp.auth.dto.UserInfoVO;
import com.cmpp.auth.service.AuthService;
import com.cmpp.auth.service.CaptchaService;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 认证接口
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Tag(name = "认证授权")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final CaptchaService captchaService;

    @Operation(summary = "账号密码登录")
    @PostMapping("/login")
    @OperLog(title = "用户登录", businessType = OperLogType.LOGIN)
    public Result<LoginVO> login(@Valid @RequestBody LoginDTO dto, HttpServletRequest request) {
        return Result.ok(authService.login(dto, request.getRemoteAddr()));
    }

    @Operation(summary = "退出登录")
    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout();
        return Result.ok();
    }

    @Operation(summary = "获取当前登录用户信息(角色/权限)")
    @GetMapping("/userinfo")
    public Result<UserInfoVO> userInfo() {
        return Result.ok(authService.currentUserInfo());
    }

    @Operation(summary = "获取图形验证码")
    @GetMapping("/captcha")
    public Result<CaptchaVO> captcha() {
        return Result.ok(captchaService.generate());
    }

    @Operation(summary = "修改当前用户密码")
    @PutMapping("/password")
    @OperLog(title = "修改密码", businessType = OperLogType.UPDATE)
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordDTO dto) {
        authService.changePassword(dto.getOldPassword(), dto.getNewPassword());
        return Result.ok();
    }
}
