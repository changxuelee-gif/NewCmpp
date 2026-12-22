package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysUserGroup;
import com.cmpp.system.service.SysUserGroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 用户组管理(对齐旧 cmpp_group / cmpp_user_group)
 * <p>开发者: licx 2026-12 全新重构</p>
 * 权限标识: system:group:list/add/edit/remove
 */
@Tag(name = "系统管理-用户组")
@RestController
@RequestMapping("/api/v1/system/user-groups")
@RequiredArgsConstructor
public class SysUserGroupController {

    private final SysUserGroupService groupService;

    @Operation(summary = "分页查询用户组")
    @GetMapping("/page")
    @SaCheckPermission("system:group:list")
    public Result<PageResult<SysUserGroup>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "10") long pageSize,
                                                 @RequestParam(required = false) String keyword) {
        return Result.ok(groupService.pageGroups(pageNum, pageSize, keyword));
    }

    @Operation(summary = "全部启用用户组(下拉用)")
    @GetMapping("/list")
    @SaCheckPermission("system:group:list")
    public Result<List<SysUserGroup>> list() {
        return Result.ok(groupService.listEnabled());
    }

    @Operation(summary = "新增用户组")
    @PostMapping
    @SaCheckPermission("system:group:add")
    @OperLog(title = "用户组", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody SysUserGroup group) {
        groupService.createGroup(group);
        return Result.ok();
    }

    @Operation(summary = "更新用户组")
    @PutMapping
    @SaCheckPermission("system:group:edit")
    @OperLog(title = "用户组", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody SysUserGroup group) {
        groupService.updateGroup(group);
        return Result.ok();
    }

    @Operation(summary = "删除用户组(同时清理成员)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("system:group:remove")
    @OperLog(title = "用户组", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        groupService.deleteGroup(id);
        return Result.ok();
    }

    @Operation(summary = "查询用户组成员用户 ID 集合")
    @GetMapping("/{id}/members")
    @SaCheckPermission("system:group:list")
    public Result<List<Long>> members(@PathVariable Long id) {
        return Result.ok(groupService.listMemberUserIds(id));
    }

    @Operation(summary = "全量覆盖分配用户组成员")
    @PutMapping("/{id}/members")
    @SaCheckPermission("system:group:edit")
    @OperLog(title = "用户组成员分配", businessType = OperLogType.UPDATE)
    public Result<Void> assignMembers(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        groupService.assignMembers(id, body.get("userIds"));
        return Result.ok();
    }

    @Operation(summary = "旧 cmpp_group/cmpp_user_group 幂等导入")
    @PostMapping("/import")
    @SaCheckPermission("system:group:add")
    @OperLog(title = "用户组-旧库导入", businessType = OperLogType.INSERT)
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        return Result.ok(groupService.importLegacy(body));
    }
}
