package com.cmpp.business.form.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.convert.LegacyFormConfigConverter;
import com.cmpp.business.form.dto.FormFieldError;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.entity.FormDefVersion;
import com.cmpp.business.form.hook.FormHookDispatcher;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.form.mapper.FormDefMapper;
import com.cmpp.business.form.mapper.FormDefVersionMapper;
import com.cmpp.business.form.service.FormService;
import com.cmpp.business.form.validator.FormDataValidator;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 表单引擎服务实现
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1: 表单定义 + data_json 混合存储(ADR-02);
 * 阶段2: 设计器发布版本快照、按 Schema 服务端校验提交、search_text 冗余检索;
 * 阶段5: 旧 cmpp_formconfig 配置导入、列表视图动态查询/排序、CSV 导出、frm_* 批量迁移与批次回滚、
 *        表单数据生命周期钩子(阶段7 脚本引擎接入点)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FormServiceImpl implements FormService {

    private final FormDefMapper formDefMapper;
    private final FormDataMapper formDataMapper;
    private final FormDefVersionMapper formDefVersionMapper;
    private final FormDataValidator formDataValidator;
    private final LegacyFormConfigConverter legacyConverter;
    private final FormHookDispatcher hookDispatcher;
    /** 阶段9b-6b-2 数据权限/节点隔离助手 */
    private final DataScopeHelper dataScopeHelper;

    @Override
    public PageResult<FormDef> pageForms(long pageNum, long pageSize, String keyword, Long nodeId) {
        // 阶段9b-6b-2 节点访问授权收口(始终生效): 普通用户显式越权 nodeId 直接 10003
        dataScopeHelper.checkNodeAccessible(nodeId);
        Page<FormDef> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<FormDef> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.like(FormDef::getFormName, keyword).or().like(FormDef::getFormCode, keyword);
        }
        if (nodeId != null) {
            qw.eq(FormDef::getNodeId, nodeId);
        }
        // 阶段9b-6b-2 行级数据范围(开关默认关): scope=2 本节点 / scope=3 本人
        dataScopeHelper.applyDataScope(qw, nodeId, "node_id", "create_by");
        qw.orderByDesc(FormDef::getId);
        formDefMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    @Override
    public PageResult<FormDef> pagePublishedForms(long pageNum, long pageSize, String keyword, Long nodeId) {
        // 阶段9b-6b-2b 运行时填报: 业务人员只可见已发布(status=1)表单, 草稿/未发布不进入运行时
        dataScopeHelper.checkNodeAccessible(nodeId);
        Page<FormDef> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<FormDef> qw = new LambdaQueryWrapper<>();
        qw.eq(FormDef::getStatus, 1);
        if (keyword != null && !keyword.isBlank()) {
            // 用 and(...) 包裹 OR, 避免与后续 node_id 条件产生 AND/OR 优先级歧义
            qw.and(w -> w.like(FormDef::getFormName, keyword).or().like(FormDef::getFormCode, keyword));
        }
        if (nodeId != null) {
            qw.eq(FormDef::getNodeId, nodeId);
        }
        // 阶段9b-6b-2 行级数据范围(开关默认关): scope=2 本节点 / scope=3 本人
        dataScopeHelper.applyDataScope(qw, nodeId, "node_id", "create_by");
        qw.orderByDesc(FormDef::getId);
        formDefMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    @Override
    public FormDef getForm(Long id) {
        FormDef form = formDefMapper.selectById(id);
        if (form == null) {
            throw new BusinessException(ResultCode.FORM_NOT_FOUND);
        }
        return form;
    }

    @Override
    public Long saveForm(FormDef form) {
        if (form.getId() == null) {
            if (form.getVersion() == null) {
                form.setVersion(1);
            }
            if (form.getStatus() == null) {
                form.setStatus(0);
            }
            if (form.getNodeId() == null) {
                form.setNodeId(CommonConstants.DEFAULT_NODE_ID);
            }
            if (form.getStorageMode() == null) {
                form.setStorageMode("JSON");
            }
            if (form.getSource() == null) {
                form.setSource("manual");
            }
            formDefMapper.insert(form);
        } else {
            FormDef old = formDefMapper.selectById(form.getId());
            if (old == null) {
                throw new BusinessException(ResultCode.FORM_NOT_FOUND);
            }
            // 草稿保存不递增版本; 版本号仅在发布时 +1, 保留旧版本号防止前端未回传被置空。
            if (form.getVersion() == null) {
                form.setVersion(old.getVersion());
            }
            formDefMapper.updateById(form);
        }
        return form.getId();
    }

    @Override
    public void deleteForm(Long id) {
        formDefMapper.deleteById(id);
    }

    @Override
    public Integer publishForm(Long id) {
        FormDef form = getForm(id);
        if (formDataValidator.listFields(form.getConfigJson()).isEmpty()) {
            throw new BusinessException(ResultCode.FORM_DESIGN_EMPTY);
        }
        int newVersion = (form.getVersion() == null ? 1 : form.getVersion()) + 1;
        form.setStatus(1);
        form.setVersion(newVersion);
        formDefMapper.updateById(form);

        FormDefVersion snapshot = new FormDefVersion();
        snapshot.setFormId(id);
        snapshot.setVersion(newVersion);
        snapshot.setConfigJson(form.getConfigJson());
        snapshot.setPublishBy(currentLoginId());
        snapshot.setPublishTime(LocalDateTime.now());
        formDefVersionMapper.insert(snapshot);
        return newVersion;
    }

    @Override
    public PageResult<FormData> pageData(Long formId, long pageNum, long pageSize, String keyword) {
        return pageData(formId, pageNum, pageSize, keyword, null, null, null);
    }

    @Override
    public PageResult<FormData> pageData(Long formId, long pageNum, long pageSize, String keyword,
                                        Map<String, String> filters, String sortField, String sortOrder) {
        FormDef form = getForm(formId);
        Set<String> allowed = allowedFieldNames(form);
        Page<FormData> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<FormData> qw = buildDataQuery(formId, keyword, filters, sortField, sortOrder, allowed);
        formDataMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    /** 构造数据查询条件(分页与导出复用), 字段名经 Schema 白名单校验, 防 JSON 路径注入。 */
    private LambdaQueryWrapper<FormData> buildDataQuery(Long formId, String keyword,
                                                        Map<String, String> filters, String sortField,
                                                        String sortOrder, Set<String> allowed) {
        LambdaQueryWrapper<FormData> qw = new LambdaQueryWrapper<FormData>()
                .eq(FormData::getFormId, formId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like(FormData::getSearchText, kw).or().like(FormData::getDataJson, kw));
        }
        if (filters != null) {
            for (Map.Entry<String, String> e : filters.entrySet()) {
                String field = e.getKey();
                String val = e.getValue();
                if (field == null || val == null || val.isBlank()) {
                    continue;
                }
                if (!allowed.contains(field)) {
                    // 非 Schema 字段直接忽略, 不拼接 SQL
                    continue;
                }
                // JSON_EXTRACT 路径以参数占位传入, 模糊值参数化, 杜绝注入
                qw.apply("JSON_UNQUOTE(JSON_EXTRACT(data_json, {0})) LIKE {1}",
                        "$." + field, "%" + val.trim() + "%");
            }
        }
        if (sortField != null && !sortField.isBlank() && allowed.contains(sortField)) {
            String order = "asc".equalsIgnoreCase(sortOrder) ? "ASC" : "DESC";
            // 排序字段已白名单校验(仅字母数字下划线), 可安全拼接标识符
            qw.last("ORDER BY JSON_UNQUOTE(JSON_EXTRACT(data_json,'$." + sortField + "')) " + order + ", id DESC");
        } else {
            qw.orderByDesc(FormData::getId);
        }
        return qw;
    }

    /** 收集表单 Schema 中全部合法字段名(含 listConfig 冗余声明)。 */
    private Set<String> allowedFieldNames(FormDef form) {
        Set<String> names = new HashSet<>();
        for (JsonNode f : formDataValidator.listFields(form.getConfigJson())) {
            JsonNode key = f.get("field");
            if (key != null && !key.asText().isBlank()) {
                names.add(key.asText());
            }
        }
        return names;
    }

    @Override
    public Long saveData(FormData data) {
        if (data.getFormId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "formId 不能为空");
        }
        FormDef form = formDefMapper.selectById(data.getFormId());
        if (form == null) {
            throw new BusinessException(ResultCode.FORM_NOT_FOUND);
        }
        if (data.getNodeId() == null) {
            data.setNodeId(form.getNodeId());
        }
        if (data.getStatus() == null) {
            data.setStatus(0);
        }
        if (data.getId() == null) {
            formDataMapper.insert(data);
        } else {
            formDataMapper.updateById(data);
        }
        return data.getId();
    }

    @Override
    public FormData submitData(FormData data) {
        if (data.getFormId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "formId 不能为空");
        }
        FormDef form = formDefMapper.selectById(data.getFormId());
        if (form == null) {
            throw new BusinessException(ResultCode.FORM_NOT_FOUND);
        }

        // 1) 解析提交 JSON
        Map<String, Object> dataMap;
        try {
            dataMap = formDataValidator.parseDataJson(data.getDataJson());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, e.getMessage());
        }

        // 2) 按设计器 Schema 服务端校验
        List<FormFieldError> errors = formDataValidator.validate(form.getConfigJson(), dataMap);
        if (!errors.isEmpty()) {
            String message = "表单校验未通过: " + String.join("; ",
                    errors.stream().map(e -> e.getLabel() + " " + e.getMessage()).toList());
            throw new BusinessException(ResultCode.FORM_DATA_INVALID, message).withData(errors);
        }

        // 2.5) beforeSubmit 钩子(阶段5 扩展点, 阶段7 脚本引擎接入); 钩子可改写 dataMap
        hookDispatcher.beforeSubmit(form, dataMap);

        // 3) 规范化存储 + 冗余检索文本
        data.setDataJson(formDataValidator.toJson(dataMap));
        data.setSearchText(formDataValidator.buildSearchText(form.getConfigJson(), dataMap));
        if (data.getNodeId() == null) {
            data.setNodeId(form.getNodeId());
        }
        data.setStatus(1);

        if (data.getId() == null) {
            formDataMapper.insert(data);
        } else {
            formDataMapper.updateById(data);
        }

        // 4) afterSubmit 钩子(异常隔离, 不影响提交结果)
        hookDispatcher.afterSubmit(form, data);
        return data;
    }

    @Override
    public FormData getDataDetail(Long id) {
        FormData data = formDataMapper.selectById(id);
        if (data == null) {
            throw new BusinessException(ResultCode.FORM_DATA_NOT_FOUND);
        }
        return data;
    }

    @Override
    public void deleteData(Long id) {
        FormData data = formDataMapper.selectById(id);
        formDataMapper.deleteById(id);
        if (data != null) {
            FormDef form = formDefMapper.selectById(data.getFormId());
            if (form != null) {
                hookDispatcher.afterDelete(form, data);
            }
        }
    }

    // ==================== 阶段5: 旧配置导入 / 通用导入 ====================

    @Override
    public List<Map<String, Object>> importLegacyForms(List<Map<String, Object>> forms) {
        List<Map<String, Object>> results = new ArrayList<>();
        if (forms == null) {
            return results;
        }
        for (Map<String, Object> item : forms) {
            String formCode = str(item.get("formCode"));
            String formName = str(item.get("formName"));
            String tableName = str(item.get("tableName"));
            Long nodeId = toLong(item.get("nodeId"));
            String legacyConfig = str(item.get("legacyConfig"));
            if (formCode == null || formCode.isBlank()) {
                results.add(importResult(null, null, "failed", 0, "缺少 formCode"));
                continue;
            }
            try {
                // 后端统一完成两代旧 JSON → 新 Schema 转换
                String newConfig = legacyConverter.convert(legacyConfig, formName);
                int fieldCount = formDataValidator.listFields(newConfig).size();
                FormDef existing = formDefMapper.selectOne(new LambdaQueryWrapper<FormDef>()
                        .eq(FormDef::getFormCode, formCode).last("LIMIT 1"));
                String action;
                Long formId;
                if (existing == null) {
                    FormDef f = new FormDef();
                    f.setFormCode(formCode);
                    f.setFormName(formName != null && !formName.isBlank() ? formName : "表单_" + formCode);
                    f.setTableName(tableName);
                    f.setStorageMode("JSON");
                    f.setSource("legacy");
                    f.setConfigJson(newConfig);
                    f.setStatus(0);
                    f.setVersion(1);
                    f.setNodeId(nodeId != null ? nodeId : CommonConstants.DEFAULT_NODE_ID);
                    formDefMapper.insert(f);
                    formId = f.getId();
                    action = "created";
                } else {
                    if (formName != null && !formName.isBlank()) {
                        existing.setFormName(formName);
                    }
                    if (tableName != null && !tableName.isBlank()) {
                        existing.setTableName(tableName);
                    }
                    existing.setConfigJson(newConfig);
                    existing.setSource("legacy");
                    existing.setStorageMode("JSON");
                    if (nodeId != null) {
                        existing.setNodeId(nodeId);
                    }
                    formDefMapper.updateById(existing);
                    formId = existing.getId();
                    action = "updated";
                }
                results.add(importResult(formCode, String.valueOf(formId), action, fieldCount, null));
            } catch (Exception e) {
                log.warn("旧表单导入失败 formCode={}: {}", formCode, e.getMessage());
                results.add(importResult(formCode, null, "failed", 0, e.getMessage()));
            }
        }
        return results;
    }

    @Override
    public List<Map<String, Object>> importForms(List<FormDef> forms) {
        List<Map<String, Object>> results = new ArrayList<>();
        if (forms == null) {
            return results;
        }
        for (FormDef f : forms) {
            if (f.getFormCode() == null || f.getFormCode().isBlank()) {
                results.add(importResult(null, null, "failed", 0, "缺少 formCode"));
                continue;
            }
            int fieldCount = f.getConfigJson() == null ? 0 : formDataValidator.listFields(f.getConfigJson()).size();
            FormDef existing = formDefMapper.selectOne(new LambdaQueryWrapper<FormDef>()
                    .eq(FormDef::getFormCode, f.getFormCode()).last("LIMIT 1"));
            String action;
            Long formId;
            if (existing == null) {
                if (f.getStorageMode() == null) {
                    f.setStorageMode("JSON");
                }
                if (f.getSource() == null) {
                    f.setSource("manual");
                }
                if (f.getStatus() == null) {
                    f.setStatus(0);
                }
                if (f.getVersion() == null) {
                    f.setVersion(1);
                }
                if (f.getNodeId() == null) {
                    f.setNodeId(CommonConstants.DEFAULT_NODE_ID);
                }
                formDefMapper.insert(f);
                formId = f.getId();
                action = "created";
            } else {
                f.setId(existing.getId());
                formDefMapper.updateById(f);
                formId = existing.getId();
                action = "updated";
            }
            results.add(importResult(f.getFormCode(), String.valueOf(formId), action, fieldCount, null));
        }
        return results;
    }

    private Map<String, Object> importResult(String formCode, String formId, String action,
                                             int fieldCount, String error) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("formCode", formCode);
        m.put("formId", formId);
        m.put("action", action);
        m.put("fieldCount", fieldCount);
        if (error != null) {
            m.put("error", error);
        }
        return m;
    }

    // ==================== 阶段5: CSV 导出 ====================

    @Override
    public byte[] exportCsv(Long formId, String keyword, Map<String, String> filters,
                            String sortField, String sortOrder) {
        FormDef form = getForm(formId);
        // 复用列表查询(含白名单过滤/排序), 单页上限 10 万行防止 OOM; 超量请走迁移器/异步导出
        PageResult<FormData> pageResult = pageData(formId, 1, 100000, keyword, filters, sortField, sortOrder);
        List<FormData> records = pageResult.getRecords();
        List<JsonNode> fields = formDataValidator.listFields(form.getConfigJson());

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM, Excel 打开中文不乱码
        List<String> header = new ArrayList<>();
        for (JsonNode f : fields) {
            header.add(text(f, "label"));
        }
        header.add("业务键");
        header.add("状态");
        header.add("提交时间");
        sb.append(csvLine(header));

        for (FormData d : records) {
            Map<String, Object> obj = parseDataMap(d.getDataJson());
            List<String> row = new ArrayList<>();
            for (JsonNode f : fields) {
                String key = text(f, "field");
                row.add(obj == null ? "" : String.valueOf(obj.getOrDefault(key, "")));
            }
            row.add(d.getBizKey() == null ? "" : d.getBizKey());
            row.add(statusText(d.getStatus()));
            row.add(d.getCreateTime() == null ? "" : d.getCreateTime().toString());
            sb.append(csvLine(row));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String csvLine(List<String> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(csvEscape(cells.get(i)));
        }
        sb.append("\r\n");
        return sb.toString();
    }

    private String csvEscape(String v) {
        if (v == null) {
            return "";
        }
        String s = v;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private String statusText(Integer status) {
        if (status == null) {
            return "草稿";
        }
        return switch (status) {
            case 1 -> "已提交";
            case 2 -> "审批通过";
            case 3 -> "审批驳回";
            default -> "草稿";
        };
    }

    // ==================== 阶段5: frm_* 批量迁移与回滚 ====================

    @Override
    public Map<String, Object> importDataBatch(Long formId, String batchId, List<Map<String, Object>> rows,
                                               boolean skipValidation) {
        FormDef form = getForm(formId);
        if (batchId == null || batchId.isBlank()) {
            batchId = "B" + System.currentTimeMillis();
        }
        int success = 0;
        List<Map<String, Object>> errors = new ArrayList<>();
        if (rows != null) {
            int index = 0;
            for (Map<String, Object> row : rows) {
                index++;
                try {
                    Map<String, Object> dataMap = new LinkedHashMap<>(row);
                    // 迁移器约定: 旧主键放 __bizKey, 其余列(含 id)进入 data_json
                    Object bizKeyObj = dataMap.remove("__bizKey");
                    String bizKey = bizKeyObj == null ? null : String.valueOf(bizKeyObj);

                    // 迁移保真模式(skipValidation=true): 旧库既成数据允许 null/越界/选项外值,
                    // 不做必填与选项严格拦截, 保证全量入库; 业务在线提交仍走 submitData 严格校验。
                    if (!skipValidation) {
                        List<FormFieldError> errs = formDataValidator.validate(form.getConfigJson(), dataMap);
                        if (!errs.isEmpty()) {
                            String msg = String.join("; ", errs.stream()
                                    .map(e -> e.getLabel() + " " + e.getMessage()).toList());
                            errors.add(Map.of("index", index, "message", msg));
                            continue;
                        }
                    }
                    FormData d = new FormData();
                    d.setFormId(formId);
                    d.setNodeId(form.getNodeId());
                    d.setBatchId(batchId);
                    d.setBizKey(bizKey);
                    d.setDataJson(formDataValidator.toJson(dataMap));
                    d.setSearchText(formDataValidator.buildSearchText(form.getConfigJson(), dataMap));
                    d.setStatus(1);
                    formDataMapper.insert(d);
                    success++;
                } catch (Exception e) {
                    errors.add(Map.of("index", index, "message", String.valueOf(e.getMessage())));
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", rows == null ? 0 : rows.size());
        result.put("success", success);
        result.put("failed", errors.size());
        result.put("batchId", batchId);
        result.put("errors", errors);
        return result;
    }

    @Override
    public int rollbackBatch(String batchId) {
        if (batchId == null || batchId.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "batchId 不能为空");
        }
        // 逻辑删除(可恢复), MP 自动追加 deleted=0 条件
        return formDataMapper.delete(new LambdaQueryWrapper<FormData>().eq(FormData::getBatchId, batchId));
    }

    // ==================== 工具 ====================

    private Map<String, Object> parseDataMap(String dataJson) {
        if (dataJson == null || dataJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return formDataValidator.parseDataJson(dataJson);
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? "" : v.asText();
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private Long toLong(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String currentLoginId() {
        try {
            if (StpUtil.isLogin()) {
                return StpUtil.getLoginIdAsString();
            }
        } catch (Exception ignored) {
            // 未登录场景兜底
        }
        return "0";
    }
}
