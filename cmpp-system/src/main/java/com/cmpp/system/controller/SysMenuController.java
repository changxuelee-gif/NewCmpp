package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.Result;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysMenu;
import com.cmpp.system.mapper.SysMenuMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 菜单/权限管理
 * <p>开发者: licx 2026-12 全新重构</p>
 * 权限标识: system:menu:list/add/edit/remove
 */
@Tag(name = "系统管理-菜单")
@RestController
@RequestMapping("/api/v1/system/menus")
@RequiredArgsConstructor
public class SysMenuController {

    private final SysMenuMapper menuMapper;

    @Operation(summary = "全部菜单(按排序号升序, 前端组树)")
    @GetMapping("/list")
    @SaCheckPermission("system:menu:list")
    public Result<List<SysMenu>> list() {
        return Result.ok(menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                .orderByAsc(SysMenu::getSortNo).orderByAsc(SysMenu::getId)));
    }

    @Operation(summary = "新增菜单")
    @PostMapping
    @SaCheckPermission("system:menu:add")
    @OperLog(title = "菜单管理", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody SysMenu menu) {
        menuMapper.insert(menu);
        return Result.ok();
    }

    @Operation(summary = "更新菜单")
    @PutMapping
    @SaCheckPermission("system:menu:edit")
    @OperLog(title = "菜单管理", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody SysMenu menu) {
        menuMapper.updateById(menu);
        return Result.ok();
    }

    @Operation(summary = "删除菜单(存在子菜单时拒绝)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("system:menu:remove")
    @OperLog(title = "菜单管理", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        Long childCount = menuMapper.selectCount(new LambdaQueryWrapper<SysMenu>()
                .eq(SysMenu::getParentId, id));
        if (childCount != null && childCount > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该菜单存在子菜单, 请先删除子菜单");
        }
        menuMapper.deleteById(id);
        return Result.ok();
    }
}
