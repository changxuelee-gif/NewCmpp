package com.cmpp.business.form.convert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 旧 CMPP 表单配置(cmpp_formconfig.config) → 新设计器 configJson 转换器(阶段5)。
 * <p>
 * 旧库存在两代配置格式, 本转换器全部兼容:
 * <ul>
 *   <li>格式 A(三元组数组): {@code fieldsConfig.fields = [["resourceId","单期ID","INT"], ...]},
 *       顶层另有 searchable/sortable 字段名数组;</li>
 *   <li>格式 B(对象数组): {@code fieldsConfig.fieldsConfig = [{"f_name","f_title","f_type","f_length",
 *       "f_allowNull","l_allowSearch","l_allowSort","indexType"}, ...]}。</li>
 * </ul>
 * 转换产物对齐新设计器 Schema: {@code {formName, layout, fields:[{field,label,type,required,maxLength,
 * searchable,sortable,listShow,legacyType}], listConfig:{searchFields,sortFields,columns,pageSize}}}。
 * <p>
 * 开发者: licx 2026-12 全新重构; 旧系统 416 个表单/5839 字段, 本转换器为全量平移的配置入口。
 */
@Slf4j
@Component
public class LegacyFormConfigConverter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 转换旧 config JSON 字符串。
     *
     * @param legacyConfig 旧 cmpp_formconfig.config 原文
     * @param formName     表单名称(旧 name)
     * @return 新设计器 configJson 字符串; 解析失败时返回仅含空 fields 的安全 JSON(不抛异常, 保证导入不中断)
     */
    public String convert(String legacyConfig, String formName) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("formName", formName);
        result.put("source", "legacy");
        result.put("layout", Map.of("columns", 1, "labelWidth", "110px"));

        List<Map<String, Object>> fields = new ArrayList<>();
        Set<String> searchFields = new LinkedHashSet<>();
        Set<String> sortFields = new LinkedHashSet<>();

        if (legacyConfig != null && !legacyConfig.isBlank()) {
            try {
                JsonNode root = MAPPER.readTree(legacyConfig);
                JsonNode fc = root.path("fieldsConfig");

                // 1) 格式 B(优先): fieldsConfig.fieldsConfig 为对象数组
                //    含 f_allowNull/l_allowSearch/l_allowSort 等完整元数据; 真实库中部分系统表单
                //    (如 frm_224)同时保留 B 对象数组与 A 三元组两份, 必须互斥只取 B, 否则字段重复。
                JsonNode bNode = fc.path("fieldsConfig");
                boolean hasObjectArray = bNode.isArray() && bNode.size() > 0 && bNode.get(0).isObject();
                if (hasObjectArray) {
                    for (JsonNode item : bNode) {
                        convertObjectField(item, fields, searchFields, sortFields);
                    }
                } else {
                    // 2) 格式 A(旧三元组) 或 fields 内对象数组: fieldsConfig.fields
                    JsonNode fieldsNode = fc.path("fields");
                    if (fieldsNode.isArray()) {
                        for (JsonNode item : fieldsNode) {
                            if (item.isArray()) {
                                convertTupleField(item, fields, searchFields, sortFields);
                            } else if (item.isObject()) {
                                convertObjectField(item, fields, searchFields, sortFields);
                            }
                        }
                    }
                }

                // 3) 格式 A 顶层 searchable/sortable 字段名数组补充
                //    旧库两代位置不一: 多数在 config 根节点, 个别嵌在 fieldsConfig 内, 两处都兼容;
                //    节点可能是数组, 也可能是逗号/分号分隔字符串。
                collectNameSet(root.path("searchable"), searchFields);
                collectNameSet(root.path("sortable"), sortFields);
                collectNameSet(fc.path("searchable"), searchFields);
                collectNameSet(fc.path("sortable"), sortFields);
            } catch (Exception e) {
                log.warn("旧表单 config 解析失败, 保留空字段: formName={}, err={}", formName, e.getMessage());
            }
        }

        // 3.1) 顶层 searchable/sortable 集合回写到字段级开关, 供设计器回显与数据列表使用
        for (Map<String, Object> f : fields) {
            String fn = String.valueOf(f.get("field"));
            if (searchFields.contains(fn)) {
                f.put("searchable", true);
            }
            if (sortFields.contains(fn)) {
                f.put("sortable", true);
            }
        }

        result.put("fields", fields);

        // 列表视图配置: 数据列表页据此动态生成查询条件/列/排序
        Map<String, Object> listConfig = new LinkedHashMap<>();
        listConfig.put("searchFields", new ArrayList<>(searchFields));
        listConfig.put("sortFields", new ArrayList<>(sortFields));
        List<String> columns = fields.stream().map(f -> String.valueOf(f.get("field"))).toList();
        listConfig.put("columns", columns);
        listConfig.put("pageSize", 20);
        result.put("listConfig", listConfig);

        try {
            return MAPPER.writeValueAsString(result);
        } catch (Exception e) {
            throw new IllegalStateException("转换结果序列化失败: " + e.getMessage(), e);
        }
    }

    /** 格式 A 三元组: [字段名, 中文标题, 旧类型] */
    private void convertTupleField(JsonNode item, List<Map<String, Object>> fields,
                                   Set<String> searchFields, Set<String> sortFields) {
        if (item.size() < 3) {
            return;
        }
        String name = item.get(0).asText("").trim();
        String title = item.get(1).asText(name);
        String rawType = item.get(2).asText("");
        if (name.isBlank()) {
            return;
        }
        Map<String, Object> f = baseField(name, title, rawType, 0, false, false);
        fields.add(f);
    }

    /** 格式 B 对象: f_name/f_title/f_type/f_length/f_allowNull/l_allowSearch/l_allowSort */
    private void convertObjectField(JsonNode item, List<Map<String, Object>> fields,
                                    Set<String> searchFields, Set<String> sortFields) {
        String name = text(item, "f_name");
        if (name == null || name.isBlank()) {
            return;
        }
        String title = textOrDefault(item, "f_title", name);
        String rawType = textOrDefault(item, "f_type", "VARCHAR");
        int length = item.path("f_length").asInt(0);
        // f_allowNull=false 表示必填
        boolean required = !item.path("f_allowNull").asBoolean(true);
        boolean searchable = item.path("l_allowSearch").asBoolean(false);
        boolean sortable = item.path("l_allowSort").asBoolean(false);
        Map<String, Object> f = baseField(name, title, rawType, length, required, searchable);
        f.put("sortable", sortable);
        if (searchable) {
            searchFields.add(name);
        }
        if (sortable) {
            sortFields.add(name);
        }
        fields.add(f);
    }

    /** 组装单个新字段定义 */
    private Map<String, Object> baseField(String name, String title, String rawType,
                                          int length, boolean required, boolean searchable) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("field", name);
        f.put("label", title);
        f.put("type", mapLegacyType(rawType, length));
        f.put("required", required);
        f.put("listShow", true);
        f.put("searchable", searchable);
        f.put("sortable", false);
        f.put("legacyType", rawType);
        // 文本类字段保留长度约束(0 或超大长度不写入, 避免误限制)
        if (length > 0 && length <= 10000 && ("input".equals(f.get("type")) || "textarea".equals(f.get("type")))) {
            f.put("maxLength", length);
        }
        return f;
    }

    /**
     * 旧 MySQL 类型 → 新设计器控件类型。
     * 映射原则: 数值→number, 日期时间→date/datetime, 长文本→textarea, 其余→input;
     * BIT 单独映射 switch(状态位)。
     */
    public static String mapLegacyType(String rawType, int length) {
        if (rawType == null) {
            return "input";
        }
        String t = rawType.trim().toUpperCase();
        if (t.contains("BIT")) {
            return "switch";
        }
        if (t.contains("INT") || t.contains("DECIMAL") || t.contains("DOUBLE")
                || t.contains("FLOAT") || t.contains("NUMERIC") || t.contains("NUMBER")) {
            return "number";
        }
        if (t.contains("DATETIME") || t.contains("TIMESTAMP")) {
            return "datetime";
        }
        if (t.contains("DATE")) {
            return "date";
        }
        if (t.contains("TEXT") || t.contains("CLOB") || t.contains("BLOB")) {
            return "textarea";
        }
        if (t.contains("VARCHAR") || t.contains("CHAR")) {
            return length > 255 ? "textarea" : "input";
        }
        return "input";
    }

    /** 收集 searchable/sortable 字段名(兼容 JSON 数组或逗号/分号分隔字符串) */
    private void collectNameSet(JsonNode node, Set<String> target) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode n : node) {
                String s = n.asText("").trim();
                if (!s.isBlank()) {
                    target.add(s);
                }
            }
        } else if (node.isTextual()) {
            for (String s : node.asText().split("[,;，；]")) {
                String t = s.trim();
                if (!t.isBlank()) {
                    target.add(t);
                }
            }
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    private String textOrDefault(JsonNode node, String field, String def) {
        String v = text(node, field);
        return v == null || v.isBlank() ? def : v;
    }
}
