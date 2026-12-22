package com.cmpp.business.openapi.controller;

import com.cmpp.business.openapi.entity.OpenFieldAdapter;
import com.cmpp.business.openapi.service.FieldAdapterService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 开放接口字段适配器管理 + 运行时(阶段14a · 保真旧 XAdapterAction/AdapterService)。
 * <p>管理端复用 open:interface:* 权限; 运行时 /{id}/invoke 不挂业务权限注解,
 * 由全局 SaInterceptor 强制登录(对应旧 xlist_noauth 登录免业务权限语义)。</p>
 *
 * @author licx
 */
@Tag(name = "开放接口字段适配器(14a保真旧XAdapter)")
@RestController
@RequestMapping("/api/v1/open/field-adapters")
@RequiredArgsConstructor
public class OpenFieldAdapterController {

    private final FieldAdapterService adapterService;

    @Operation(summary = "适配器分页")
    @GetMapping("/page")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<PageResult<OpenFieldAdapter>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Long nodeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String adapterType) {
        return Result.ok(adapterService.page(pageNum, pageSize, nodeId, keyword, adapterType));
    }

    @Operation(summary = "适配器详情")
    @GetMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<OpenFieldAdapter> detail(@PathVariable Long id) {
        return Result.ok(adapterService.detail(id));
    }

    @Operation(summary = "新建适配器")
    @PostMapping
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:add")
    public Result<Long> create(@RequestBody OpenFieldAdapter body) {
        return Result.ok(adapterService.create(body));
    }

    @Operation(summary = "更新适配器")
    @PutMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<Void> update(@PathVariable Long id, @RequestBody OpenFieldAdapter body) {
        adapterService.update(id, body);
        return Result.ok();
    }

    @Operation(summary = "删除适配器")
    @DeleteMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:remove")
    public Result<Void> delete(@PathVariable Long id) {
        adapterService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "在线测试字段转换(inFields/inQuery/inSort/outData)")
    @PostMapping("/transform")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<Map<String, Object>> transform(@RequestBody Map<String, Object> body) {
        return Result.ok(adapterService.transform(body));
    }

    @Operation(summary = "适配器运行时取数(登录即可, 复用阶段13b XList)")
    @PostMapping("/{id}/invoke")
    public Result<Map<String, Object>> invoke(@PathVariable Long id,
                                              @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok(adapterService.invokeAdapter(id, body == null ? new HashMap<>() : body));
    }
}
