package com.cmpp.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysRole;
import com.cmpp.system.service.SysRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 角色管理
 * <p>开发者: licx 2026-12 全新重构</p>
 * 权限标识: system:role:list/add/edit/remove/assign
 */
@Tag(name = "系统管理-角色")
@RestController
@RequestMapping("/api/v1/system/roles")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleService roleService;

    @Operation(summary = "分页查询角色")
    @GetMapping("/page")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:list")
    public Result<PageResult<SysRole>> page(@RequestParam(defaultValue = "1") long pageNum,
                                            @RequestParam(defaultValue = "10") long pageSize,
                                            @RequestParam(required = false) String keyword) {
        Page<SysRole> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysRole> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(SysRole::getRoleName, keyword).or().like(SysRole::getRoleCode, keyword));
        }
        qw.orderByDesc(SysRole::getId);
        roleService.page(page, qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "全部启用角色(下拉用)")
    @GetMapping("/list")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:list")
    public Result<List<SysRole>> list() {
        return Result.ok(roleService.list(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getStatus, 0).orderByAsc(SysRole::getId)));
    }

    @Operation(summary = "新增角色")
    @PostMapping
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:add")
    @OperLog(title = "角色管理", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody SysRole role) {
        roleService.save(role);
        return Result.ok();
    }

    @Operation(summary = "更新角色")
    @PutMapping
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:edit")
    @OperLog(title = "角色管理", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody SysRole role) {
        roleService.updateById(role);
        return Result.ok();
    }

    @Operation(summary = "删除角色")
    @DeleteMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:remove")
    @OperLog(title = "角色管理", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        roleService.deleteRole(id);
        return Result.ok();
    }

    @Operation(summary = "查询角色已授权菜单 ID")
    @GetMapping("/{id}/menu-ids")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:list")
    public Result<List<Long>> menuIds(@PathVariable Long id) {
        return Result.ok(roleService.listMenuIds(id));
    }

    @Operation(summary = "给角色分配菜单(全量覆盖)")
    @PutMapping("/{id}/menus")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:role:assign")
    @OperLog(title = "角色授权", businessType = OperLogType.UPDATE)
    public Result<Void> assignMenus(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        roleService.assignMenus(id, body.get("menuIds"));
        return Result.ok();
    }
}
