package com.cmpp.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 图形验证码返回
 * <p>开发者: licx 2026-12 全新重构</p>
 *
 * @param captchaKey 验证码缓存 key(登录时回传)
 * @param imgBase64  data:image/png;base64 形式的图片, 前端直接绑定 <img :src>
 */
@Data
@AllArgsConstructor
public class CaptchaVO {
    private String captchaKey;
    private String imgBase64;
}
