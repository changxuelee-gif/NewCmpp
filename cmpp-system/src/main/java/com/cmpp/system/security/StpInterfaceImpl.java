package com.cmpp.system.security;

import cn.dev33.satoken.stp.StpInterface;
import com.cmpp.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sa-Token 权限/角色数据源
 * <p>
 * 开发者: licx 2026-12 全新重构
 * Sa-Token 在执行 @SaCheckPermission / @SaCheckRole 时回调本类, 数据来自 sys_user/sys_role/sys_menu。
 */
@Component
@RequiredArgsConstructor
public class StpInterfaceImpl implements StpInterface {

    private final SysUserService sysUserService;

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return sysUserService.listPermissions(Long.valueOf(loginId.toString()));
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        return sysUserService.listRoleCodes(Long.valueOf(loginId.toString()));
    }
}
