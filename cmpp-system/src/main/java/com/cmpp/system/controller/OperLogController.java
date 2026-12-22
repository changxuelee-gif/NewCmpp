package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysOperLog;
import com.cmpp.system.service.SysOperLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;

/**
 * 操作日志查询/清理
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Tag(name = "系统管理-操作日志")
@RestController
@RequestMapping("/api/v1/system/oper-logs")
@RequiredArgsConstructor
public class OperLogController {

    private final SysOperLogService operLogService;

    @Operation(summary = "分页查询操作日志")
    @GetMapping("/page")
    @SaCheckPermission("system:operlog:list")
    public Result<PageResult<SysOperLog>> page(@RequestParam(defaultValue = "1") long pageNum,
                                               @RequestParam(defaultValue = "10") long pageSize,
                                               @RequestParam(required = false) String title,
                                               @RequestParam(required = false) String operName,
                                               @RequestParam(required = false) Integer status) {
        Page<SysOperLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysOperLog> qw = new LambdaQueryWrapper<>();
        if (title != null && !title.isBlank()) {
            qw.like(SysOperLog::getTitle, title);
        }
        if (operName != null && !operName.isBlank()) {
            qw.like(SysOperLog::getOperName, operName);
        }
        if (status != null) {
            qw.eq(SysOperLog::getStatus, status);
        }
        qw.orderByDesc(SysOperLog::getOperTime);
        operLogService.page(page, qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "批量删除操作日志")
    @DeleteMapping("/{ids}")
    @SaCheckPermission("system:operlog:remove")
    @OperLog(title = "操作日志", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable String ids) {
        Arrays.stream(ids.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .forEach(id -> operLogService.removeById(Long.valueOf(id)));
        return Result.ok();
    }
}
