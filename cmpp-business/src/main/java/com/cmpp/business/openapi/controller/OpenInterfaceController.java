package com.cmpp.business.openapi.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.openapi.entity.OpenApiCallLog;
import com.cmpp.business.openapi.entity.OpenInterface;
import com.cmpp.business.openapi.service.OpenApiCallLogService;
import com.cmpp.business.openapi.service.OpenInterfaceService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 开放接口管理端(阶段 9b-3)。
 * <p>对齐旧 InterfaceManageAction: 分页/统计/详情/新增/修改/删除/脚本与模板保存/旧库导入/调用日志。</p>
 *
 * @author licx
 */
@Tag(name = "开放接口管理(9b-3)")
@RestController
@RequestMapping("/api/v1/open/interfaces")
@RequiredArgsConstructor
public class OpenInterfaceController {

    private final OpenInterfaceService interfaceService;
    private final OpenApiCallLogService callLogService;
    /** 复用 Spring 容器 ObjectMapper(已注册 JavaTimeModule 与全局时间格式), 避免裸 new 无法反序列化 LocalDateTime */
    private final ObjectMapper objectMapper;

    @Operation(summary = "开放接口分页")
    @GetMapping("/page")
    @SaCheckPermission("open:interface:list")
    public Result<PageResult<OpenInterface>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long nodeId,
            @RequestParam(required = false) Integer reqLogin,
            @RequestParam(required = false) Integer status) {
        return Result.ok(interfaceService.page(pageNum, pageSize, keyword, nodeId, reqLogin, status));
    }

    @Operation(summary = "开放接口概览统计")
    @GetMapping("/stats")
    @SaCheckPermission("open:interface:list")
    public Result<Map<String, Object>> stats() {
        return Result.ok(interfaceService.stats());
    }

    @Operation(summary = "接口详情(含脚本/模板正文)")
    @GetMapping("/{id}")
    @SaCheckPermission("open:interface:list")
    public Result<OpenInterface> detail(@PathVariable Long id) {
        return Result.ok(interfaceService.detail(id));
    }

    @Operation(summary = "新建开放接口")
    @PostMapping
    @SaCheckPermission("open:interface:add")
    public Result<OpenInterface> create(@RequestBody OpenInterface body) {
        return Result.ok(interfaceService.create(body));
    }

    @Operation(summary = "修改开放接口元数据")
    @PutMapping("/{id}")
    @SaCheckPermission("open:interface:edit")
    public Result<OpenInterface> update(@PathVariable Long id, @RequestBody OpenInterface body) {
        return Result.ok(interfaceService.update(id, body));
    }

    @Operation(summary = "删除开放接口(逻辑删除)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("open:interface:remove")
    public Result<Void> delete(@PathVariable Long id) {
        interfaceService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "保存接口脚本(JS)")
    @PutMapping("/{id}/script")
    @SaCheckPermission("open:interface:edit")
    public Result<Void> saveScript(@PathVariable Long id, @RequestBody Map<String, String> body) {
        interfaceService.saveScript(id, body == null ? null : body.get("content"));
        return Result.ok();
    }

    @Operation(summary = "保存输出模板(FreeMarker)")
    @PutMapping("/{id}/template")
    @SaCheckPermission("open:interface:edit")
    public Result<Void> saveTemplate(@PathVariable Long id, @RequestBody Map<String, String> body) {
        interfaceService.saveTemplate(id, body == null ? null : body.get("content"));
        return Result.ok();
    }

    @Operation(summary = "旧 cmpp_interface 幂等导入")
    @PostMapping("/import")
    @SaCheckPermission("open:interface:import")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        List<OpenInterface> list = objectMapper.convertValue(
                body == null ? null : body.get("interfaces"),
                new TypeReference<List<OpenInterface>>() {
                });
        return Result.ok(interfaceService.importLegacy(list));
    }

    @Operation(summary = "调用审计日志分页")
    @GetMapping("/call-logs/page")
    @SaCheckPermission("open:calllog:list")
    public Result<PageResult<OpenApiCallLog>> callLogs(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Long interfaceId,
            @RequestParam(required = false) String status) {
        return Result.ok(callLogService.page(pageNum, pageSize, interfaceId, status));
    }
}
