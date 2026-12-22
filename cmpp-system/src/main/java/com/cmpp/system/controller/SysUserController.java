package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.dto.UserSaveDTO;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 系统用户管理
 * <p>开发者: licx 2026-12 全新重构</p>
 * 权限标识: system:user:list/add/edit/remove/reset
 */
@Tag(name = "系统管理-用户")
@RestController
@RequestMapping("/api/v1/system/users")
@RequiredArgsConstructor
public class SysUserController {

    private final SysUserService userService;

    @Operation(summary = "分页查询用户")
    @GetMapping("/page")
    @SaCheckPermission("system:user:list")
    public Result<PageResult<SysUser>> page(@RequestParam(defaultValue = "1") long pageNum,
                                             @RequestParam(defaultValue = "10") long pageSize,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) Long nodeId) {
        return Result.ok(userService.pageUsers(pageNum, pageSize, keyword, nodeId));
    }

    @Operation(summary = "用户详情")
    @GetMapping("/{id}")
    @SaCheckPermission("system:user:list")
    public Result<SysUser> detail(@PathVariable Long id) {
        return Result.ok(userService.getById(id));
    }

    @Operation(summary = "新增用户(含角色)")
    @PostMapping
    @SaCheckPermission("system:user:add")
    @OperLog(title = "用户管理", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody UserSaveDTO dto) {
        userService.createUser(dto, dto.getRoleIds());
        return Result.ok();
    }

    @Operation(summary = "更新用户(含角色)")
    @PutMapping
    @SaCheckPermission("system:user:edit")
    @OperLog(title = "用户管理", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody UserSaveDTO dto) {
        userService.updateUser(dto, dto.getRoleIds());
        return Result.ok();
    }

    @Operation(summary = "删除用户")
    @DeleteMapping("/{id}")
    @SaCheckPermission("system:user:remove")
    @OperLog(title = "用户管理", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        userService.deleteUser(id);
        return Result.ok();
    }

    @Operation(summary = "重置密码")
    @PutMapping("/{id}/reset-password")
    @SaCheckPermission("system:user:reset")
    @OperLog(title = "用户管理", businessType = OperLogType.UPDATE)
    public Result<Void> resetPassword(@PathVariable Long id, @RequestParam String password) {
        userService.resetPassword(id, password);
        return Result.ok();
    }

    @Operation(summary = "查询用户角色 ID 集合")
    @GetMapping("/{id}/role-ids")
    @SaCheckPermission("system:user:list")
    public Result<List<Long>> roleIds(@PathVariable Long id) {
        return Result.ok(userService.listRoleIds(id));
    }

    @Operation(summary = "分配用户角色(全量覆盖)")
    @PutMapping("/{id}/roles")
    @SaCheckPermission("system:user:edit")
    @OperLog(title = "用户授权", businessType = OperLogType.UPDATE)
    public Result<Void> assignRoles(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        userService.assignRoles(id, body.get("roleIds"));
        return Result.ok();
    }

    @Operation(summary = "旧 cmpp_user 幂等导入(阶段9b-6b-2c, 旧16位MD5哈希原样保留)")
    @PostMapping("/import-legacy")
    @SaCheckPermission("system:user:add")
    @OperLog(title = "用户管理-旧库导入", businessType = OperLogType.INSERT)
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        return Result.ok(userService.importLegacyUsers(body));
    }
}
