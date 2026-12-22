package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysGroupAuthority;
import com.cmpp.system.service.SysGroupAuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 用户组权限路径规则(保真旧 cmpp_authority)。
 * <p>开发者: licx 2026-12 全新重构</p>
 * 旧系统组权限操作链: 组管理 -> 组权限弹窗(授权/排除 + 查看/添加/修改/删除/发布 + 正则)。
 * 本控制器承接该操作链, 功能级鉴权复用 system:group:* 权限标识(组管理的一部分)。
 */
@Tag(name = "系统管理-用户组权限路径规则")
@RestController
@RequestMapping("/api/v1/system/group-authorities")
@RequiredArgsConstructor
public class SysGroupAuthorityController {

    private final SysGroupAuthorityService authorityService;

    @Operation(summary = "分页查询某用户组的权限规则")
    @GetMapping("/page")
    @SaCheckPermission("system:group:list")
    public Result<PageResult<SysGroupAuthority>> page(@RequestParam(required = false) Long groupId,
                                                      @RequestParam(defaultValue = "1") long pageNum,
                                                      @RequestParam(defaultValue = "10") long pageSize,
                                                      @RequestParam(required = false) String keyword) {
        return Result.ok(authorityService.pageByGroup(groupId, pageNum, pageSize, keyword));
    }

    @Operation(summary = "查询某用户组全部权限规则(抽屉用)")
    @GetMapping("/group/{groupId}")
    @SaCheckPermission("system:group:list")
    public Result<List<SysGroupAuthority>> listByGroup(@PathVariable Long groupId) {
        return Result.ok(authorityService.listByGroup(groupId));
    }

    @Operation(summary = "操作位元数据(查看/添加/修改/删除/发布)")
    @GetMapping("/actions")
    @SaCheckPermission("system:group:list")
    public Result<List<Map<String, Object>>> actions() {
        return Result.ok(authorityService.actionMeta());
    }

    @Operation(summary = "新增组权限规则")
    @PostMapping
    @SaCheckPermission("system:group:add")
    @OperLog(title = "用户组权限规则", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody SysGroupAuthority authority) {
        authorityService.createAuthority(authority);
        return Result.ok();
    }

    @Operation(summary = "更新组权限规则")
    @PutMapping
    @SaCheckPermission("system:group:edit")
    @OperLog(title = "用户组权限规则", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody SysGroupAuthority authority) {
        authorityService.updateAuthority(authority);
        return Result.ok();
    }

    @Operation(summary = "删除组权限规则")
    @DeleteMapping("/{id}")
    @SaCheckPermission("system:group:remove")
    @OperLog(title = "用户组权限规则", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        authorityService.deleteAuthority(id);
        return Result.ok();
    }

    @Operation(summary = "旧 cmpp_authority 幂等导入")
    @PostMapping("/import")
    @SaCheckPermission("system:group:add")
    @OperLog(title = "用户组权限-旧库导入", businessType = OperLogType.INSERT)
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        return Result.ok(authorityService.importLegacyAuthorities(body));
    }

    @Operation(summary = "权限求值校验(复刻旧 SecurityManager, 供双跑比对)")
    @PostMapping("/evaluate")
    @SaCheckPermission("system:group:list")
    public Result<Map<String, Object>> evaluate(@RequestBody Map<String, Object> req) {
        return Result.ok(authorityService.evaluate(req));
    }
}
