package com.cmpp.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.cmpp.system.entity.SysRole;

import java.util.List;

/**
 * 角色服务(含角色-菜单授权)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public interface SysRoleService extends IService<SysRole> {

    /** 查询角色已授权的菜单 ID 集合 */
    List<Long> listMenuIds(Long roleId);

    /** 给角色分配菜单(全量覆盖: 先删后插) */
    void assignMenus(Long roleId, List<Long> menuIds);

    /** 删除角色并清理角色-菜单关联; 内置 admin 角色禁止删除 */
    void deleteRole(Long roleId);
}
