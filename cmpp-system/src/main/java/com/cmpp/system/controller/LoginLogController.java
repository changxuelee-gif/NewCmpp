package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysLoginLog;
import com.cmpp.system.service.SysLoginLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;

/**
 * 登录日志查询/清理
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Tag(name = "系统管理-登录日志")
@RestController
@RequestMapping("/api/v1/system/login-logs")
@RequiredArgsConstructor
public class LoginLogController {

    private final SysLoginLogService loginLogService;

    @Operation(summary = "分页查询登录日志")
    @GetMapping("/page")
    @SaCheckPermission("system:loginlog:list")
    public Result<PageResult<SysLoginLog>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                @RequestParam(defaultValue = "10") long pageSize,
                                                @RequestParam(required = false) String username,
                                                @RequestParam(required = false) Integer status) {
        Page<SysLoginLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysLoginLog> qw = new LambdaQueryWrapper<>();
        if (username != null && !username.isBlank()) {
            qw.like(SysLoginLog::getUsername, username);
        }
        if (status != null) {
            qw.eq(SysLoginLog::getStatus, status);
        }
        qw.orderByDesc(SysLoginLog::getLoginTime);
        loginLogService.page(page, qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "批量删除登录日志")
    @DeleteMapping("/{ids}")
    @SaCheckPermission("system:loginlog:remove")
    @OperLog(title = "登录日志", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable String ids) {
        Arrays.stream(ids.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .forEach(id -> loginLogService.removeById(Long.valueOf(id)));
        return Result.ok();
    }
}
