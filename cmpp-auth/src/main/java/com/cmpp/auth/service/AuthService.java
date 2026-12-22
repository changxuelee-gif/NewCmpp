package com.cmpp.auth.service;

import com.cmpp.auth.dto.LoginDTO;
import com.cmpp.auth.dto.LoginVO;
import com.cmpp.auth.dto.UserInfoVO;

/**
 * 认证服务
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public interface AuthService {

    /** 账号密码 + 验证码登录, 成功返回 Sa-Token 与基础用户信息 */
    LoginVO login(LoginDTO dto, String clientIp);

    /** 退出登录 */
    void logout();

    /** 获取当前登录用户信息(角色/权限) */
    UserInfoVO currentUserInfo();

    /** 当前登录用户修改自己的密码(校验原密码) */
    void changePassword(String oldPassword, String newPassword);
}
