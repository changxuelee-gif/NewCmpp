package com.cmpp.business.form.xlist.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.form.xlist.entity.FormListConfig;
import com.cmpp.business.form.xlist.entity.FormListConfigVersion;
import com.cmpp.business.form.xlist.service.FormListConfigService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * XList 列表视图配置接口(保真旧 develop/xlist 设计时 + runtime/xlist 运行时)。
 * <p>开发者: licx 2026-12 全新重构</p>
 * 设计时复用表单设计权限 form:def:*; 运行时取数复用 form:data:list;
 * /public/** 对应旧 xlist_noauth: 全局登录拦截仍要求登录, 但不挂业务权限(跨节点免权限),
 * 与鉴权入口 /{id}/data(xlist_auth) 形成双入口。
 */
@Tag(name = "表单引擎-XList列表视图")
@RestController
@RequestMapping("/api/v1/form-list-configs")
@RequiredArgsConstructor
public class FormListConfigController {

    private final FormListConfigService listConfigService;

    @Operation(summary = "分页查询列表视图配置")
    @GetMapping("/page")
    @SaCheckPermission("form:def:list")
    public Result<PageResult<FormListConfig>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                   @RequestParam(defaultValue = "10") long pageSize,
                                                   @RequestParam(required = false) Long nodeId,
                                                   @RequestParam(required = false) Long formId,
                                                   @RequestParam(required = false) String keyword) {
        return Result.ok(listConfigService.page(pageNum, pageSize, nodeId, formId, keyword));
    }

    @Operation(summary = "列表视图配置详情")
    @GetMapping("/{id}")
    @SaCheckPermission("form:def:list")
    public Result<FormListConfig> detail(@PathVariable Long id) {
        return Result.ok(listConfigService.detail(id));
    }

    @Operation(summary = "运行时配置下发(清洗设计时/脚本字段, 复刻旧 ListConfig.getConfig)")
    @GetMapping("/{id}/runtime-config")
    @SaCheckPermission("form:data:list")
    public Result<Map<String, Object>> runtimeConfig(@PathVariable Long id) {
        return Result.ok(listConfigService.runtimeConfig(id));
    }

    @Operation(summary = "免业务权限运行时配置下发(旧 xlist_noauth, 登录即可)")
    @GetMapping("/public/{id}/runtime-config")
    public Result<Map<String, Object>> publicRuntimeConfig(@PathVariable Long id) {
        // 全局 SaInterceptor 已强制登录; 不挂 @SaCheckPermission, 对应旧 noauth 免业务权限语义
        return Result.ok(listConfigService.runtimeConfig(id));
    }

    @Operation(summary = "版本历史(旧设计器历史记录)")
    @GetMapping("/{id}/versions")
    @SaCheckPermission("form:def:list")
    public Result<List<FormListConfigVersion>> versions(@PathVariable Long id) {
        return Result.ok(listConfigService.versions(id));
    }

    @Operation(summary = "回滚到指定版本(快照复制为当前配置)")
    @PostMapping("/{id}/rollback/{versionId}")
    @SaCheckPermission("form:def:edit")
    @OperLog(title = "XList列表配置回滚", businessType = OperLogType.UPDATE)
    public Result<Void> rollback(@PathVariable Long id, @PathVariable Long versionId) {
        listConfigService.rollback(id, versionId);
        return Result.ok();
    }

    @Operation(summary = "复制列表视图为 _copy(旧 copyListConfig)")
    @PostMapping("/{id}/copy")
    @SaCheckPermission("form:def:add")
    @OperLog(title = "XList列表配置复制", businessType = OperLogType.INSERT)
    public Result<Long> copy(@PathVariable Long id) {
        return Result.ok(listConfigService.copy(id));
    }

    @Operation(summary = "新增列表视图配置(旧 listId=0)")
    @PostMapping
    @SaCheckPermission("form:def:add")
    @OperLog(title = "XList列表配置新增", businessType = OperLogType.INSERT)
    public Result<Long> create(@RequestBody FormListConfig config) {
        return Result.ok(listConfigService.create(config));
    }

    @Operation(summary = "更新列表视图配置(旧 listId!=0, 写版本快照)")
    @PutMapping
    @SaCheckPermission("form:def:edit")
    @OperLog(title = "XList列表配置更新", businessType = OperLogType.UPDATE)
    public Result<Long> update(@RequestBody FormListConfig config) {
        return Result.ok(listConfigService.update(config));
    }

    @Operation(summary = "删除列表视图配置(旧 delListConfig)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("form:def:remove")
    @OperLog(title = "XList列表配置删除", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        listConfigService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "鉴权运行时取数(旧 xlist_auth/data, 需 form:data:list)")
    @PostMapping("/{id}/data")
    @SaCheckPermission("form:data:list")
    public Result<Map<String, Object>> data(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> query) {
        return Result.ok(listConfigService.fetchData(id, query == null ? Map.of() : query, false));
    }

    @Operation(summary = "免业务权限运行时取数(旧 xlist_noauth: 登录即可, 跨节点免权)")
    @PostMapping("/public/{id}/data")
    public Result<Map<String, Object>> publicData(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> query) {
        // 全局 SaInterceptor 已强制登录; 此处不挂 @SaCheckPermission, 对应旧 noauth 语义
        return Result.ok(listConfigService.fetchData(id, query == null ? Map.of() : query, true));
    }

    @Operation(summary = "服务端脚本注入执行(旧 XListAction.runScript)")
    @PostMapping("/{id}/run-script")
    @SaCheckPermission("form:data:list")
    @OperLog(title = "XList服务端脚本", businessType = OperLogType.OTHER)
    public Result<Map<String, Object>> runScript(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok(listConfigService.runScript(id, body == null ? Map.of() : body));
    }
}
