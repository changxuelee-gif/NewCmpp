package com.cmpp.business.form.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.service.FormService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 表单引擎接口(阶段1: 表单定义+数据; 阶段2: 设计器发布/校验提交/版本; 阶段4: 细粒度权限;
 * 阶段5: 旧配置导入/列表视图查询/CSV 导出/frm_* 批量迁移与回滚)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Tag(name = "表单引擎")
@RestController
@RequestMapping("/api/v1/forms")
@RequiredArgsConstructor
public class FormController {

    private final FormService formService;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Operation(summary = "分页查询表单定义")
    @GetMapping("/page")
    @SaCheckPermission("form:def:list")
    public Result<PageResult<FormDef>> page(@RequestParam(defaultValue = "1") long pageNum,
                                            @RequestParam(defaultValue = "10") long pageSize,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Long nodeId) {
        return Result.ok(formService.pageForms(pageNum, pageSize, keyword, nodeId));
    }

    @Operation(summary = "表单定义详情")
    @GetMapping("/{id}")
    @SaCheckPermission("form:def:list")
    public Result<FormDef> detail(@PathVariable Long id) {
        return Result.ok(formService.getForm(id));
    }

    @Operation(summary = "导出表单定义 JSON(迁移/备份)")
    @GetMapping("/{id}/export")
    @SaCheckPermission("form:def:list")
    public Result<FormDef> exportDef(@PathVariable Long id) {
        return Result.ok(formService.getForm(id));
    }

    @Operation(summary = "新增表单定义")
    @PostMapping
    @SaCheckPermission("form:def:add")
    public Result<Long> create(@RequestBody FormDef form) {
        return Result.ok(formService.saveForm(form));
    }

    @Operation(summary = "更新表单定义(草稿保存)")
    @PutMapping
    @SaCheckPermission("form:def:edit")
    public Result<Long> update(@RequestBody FormDef form) {
        return Result.ok(formService.saveForm(form));
    }

    @Operation(summary = "删除表单定义")
    @DeleteMapping("/{id}")
    @SaCheckPermission("form:def:remove")
    public Result<Void> delete(@PathVariable Long id) {
        formService.deleteForm(id);
        return Result.ok();
    }

    @Operation(summary = "发布表单(版本+1并写快照)")
    @PutMapping("/{id}/publish")
    @SaCheckPermission("form:def:publish")
    public Result<Integer> publish(@PathVariable Long id) {
        return Result.ok("发布成功", formService.publishForm(id));
    }

    @Operation(summary = "导入旧 CMPP 表单配置(cmpp_formconfig 原始 config, 后端转换为新 Schema)")
    @PostMapping("/import/legacy")
    @SaCheckPermission("form:def:add")
    public Result<List<Map<String, Object>>> importLegacy(@RequestBody Map<String, Object> body) {
        List<Map<String, Object>> forms = MAPPER.convertValue(
                body.getOrDefault("forms", List.of()), new TypeReference<List<Map<String, Object>>>() {});
        return Result.ok(formService.importLegacyForms(forms));
    }

    @Operation(summary = "通用表单定义导入(已转换的新 configJson, 按 formCode 幂等)")
    @PostMapping("/import")
    @SaCheckPermission("form:def:add")
    public Result<List<Map<String, Object>>> importForms(@RequestBody Map<String, Object> body) {
        List<FormDef> forms = MAPPER.convertValue(
                body.getOrDefault("forms", List.of()), new TypeReference<List<FormDef>>() {});
        return Result.ok(formService.importForms(forms));
    }

    @Operation(summary = "分页查询表单数据(支持关键字/列表视图动态过滤/排序)")
    @GetMapping("/{formId}/data/page")
    @SaCheckPermission("form:data:list")
    public Result<PageResult<FormData>> dataPage(@PathVariable Long formId,
                                                 @RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "10") long pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String filters,
                                                 @RequestParam(required = false) String sortField,
                                                 @RequestParam(required = false) String sortOrder) {
        Map<String, String> filterMap = parseFilters(filters);
        return Result.ok(formService.pageData(formId, pageNum, pageSize, keyword, filterMap, sortField, sortOrder));
    }

    @Operation(summary = "导出表单数据 CSV(UTF-8 BOM, Excel 可直接打开)")
    @GetMapping("/{formId}/data/export")
    @SaCheckPermission("form:data:list")
    public ResponseEntity<byte[]> exportCsv(@PathVariable Long formId,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String filters,
                                             @RequestParam(required = false) String sortField,
                                             @RequestParam(required = false) String sortOrder) {
        Map<String, String> filterMap = parseFilters(filters);
        byte[] bytes = formService.exportCsv(formId, keyword, filterMap, sortField, sortOrder);
        String filename = URLEncoder.encode("form-" + formId + "-data.csv", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }

    @Operation(summary = "新增/更新表单数据(阶段1 裸保存)")
    @PostMapping("/data")
    @SaCheckPermission("form:data:add")
    public Result<Long> saveData(@RequestBody FormData data) {
        return Result.ok(formService.saveData(data));
    }

    @Operation(summary = "按设计器 Schema 校验并提交表单数据(业务用户登录即可填报)")
    @PostMapping("/data/submit")
    public Result<FormData> submitData(@RequestBody FormData data) {
        return Result.ok("提交成功", formService.submitData(data));
    }

    @Operation(summary = "frm_* 历史数据批量导入(迁移器调用, 逐行校验, 带批次号)")
    @PostMapping("/{formId}/data/import-batch")
    @SaCheckPermission("form:data:add")
    public Result<Map<String, Object>> importDataBatch(@PathVariable Long formId,
                                                       @RequestBody Map<String, Object> body) {
        String batchId = body.get("batchId") == null ? null : String.valueOf(body.get("batchId"));
        // 迁移保真模式默认开启(历史数据先入库); 显式传 skipValidation=false 才做严格校验
        boolean skipValidation = !Boolean.FALSE.equals(body.get("skipValidation"));
        List<Map<String, Object>> rows = MAPPER.convertValue(
                body.getOrDefault("rows", List.of()), new TypeReference<List<Map<String, Object>>>() {});
        return Result.ok(formService.importDataBatch(formId, batchId, rows, skipValidation));
    }

    @Operation(summary = "按迁移批次回滚表单数据(逻辑删除)")
    @DeleteMapping("/data/batch/{batchId}")
    @SaCheckPermission("form:data:remove")
    public Result<Integer> rollbackBatch(@PathVariable String batchId) {
        return Result.ok(formService.rollbackBatch(batchId));
    }

    @Operation(summary = "表单数据详情")
    @GetMapping("/data/{id}")
    @SaCheckPermission("form:data:list")
    public Result<FormData> dataDetail(@PathVariable Long id) {
        return Result.ok(formService.getDataDetail(id));
    }

    @Operation(summary = "删除表单数据")
    @DeleteMapping("/data/{id}")
    @SaCheckPermission("form:data:remove")
    public Result<Void> deleteData(@PathVariable Long id) {
        formService.deleteData(id);
        return Result.ok();
    }

    /** 解析 filters JSON 字符串为 Map(字段名 -> 模糊值); 非法 JSON 时忽略过滤。 */
    private Map<String, String> parseFilters(String filters) {
        if (filters == null || filters.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(filters, new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            return null;
        }
    }
}
