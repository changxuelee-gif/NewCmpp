package com.cmpp.auth.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 登录成功返回
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
@Builder
public class LoginVO {

    /** Token 请求头名称(默认 Authorization) */
    private String tokenName;
    /** Token 值(前端放入 Authorization: Bearer xxx) */
    private String tokenValue;
    /** 用户 ID */
    private Long userId;
    /** 登录账号 */
    private String username;
    /** 姓名 */
    private String cnName;
    /** 头像 */
    private String avatar;
}
