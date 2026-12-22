package com.cmpp.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 修改当前用户密码入参
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
public class ChangePasswordDTO {

    /** 原密码 */
    @NotBlank(message = "原密码不能为空")
    private String oldPassword;

    /** 新密码(至少 6 位, 服务端二次校验) */
    @NotBlank(message = "新密码不能为空")
    private String newPassword;
}
