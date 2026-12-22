package com.cmpp.business.form.validator;

import com.cmpp.business.form.dto.FormFieldError;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 表单数据校验器(阶段2)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 依据表单设计器产出的 configJson(字段 Schema)对提交数据做服务端校验, 与前端动态表单规则形成双重保险。
 * 支持控件: input / textarea / number / select / radio / checkbox / date / switch。
 * 校验规则: 必填、字符串最大长度、数值范围、单选/多选枚举合法性、日期格式、正则。
 * <p>
 * 设计原则:
 * 1) configJson 缺失或无 fields 时不阻断(兼容阶段1 裸 JSON 数据);
 * 2) 一次返回全部字段错误, 便于前端集中标红;
 * 3) 不依赖 JSR-303 注解(字段由设计器动态定义, 无法静态注解)。
 *
 * @author licx
 */
@Slf4j
@Component
public class FormDataValidator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 校验提交数据。
     *
     * @param configJson 表单设计器 JSON
     * @param data       提交数据(字段 key -> 值)
     * @return 字段级错误列表; 空列表表示通过
     */
    public List<FormFieldError> validate(String configJson, Map<String, Object> data) {
        List<FormFieldError> errors = new ArrayList<>();
        JsonNode fields = extractFields(configJson);
        if (fields == null || !fields.isArray() || fields.isEmpty()) {
            return errors;
        }
        Map<String, Object> safeData = data == null ? new LinkedHashMap<>() : data;

        for (JsonNode field : fields) {
            String fieldKey = text(field, "field");
            String label = textOrDefault(field, "label", fieldKey);
            if (fieldKey == null || fieldKey.isBlank()) {
                continue;
            }
            String type = textOrDefault(field, "type", "input");
            boolean required = field.path("required").asBoolean(false);
            Object raw = safeData.get(fieldKey);

            if (isEmpty(raw)) {
                if (required) {
                    errors.add(new FormFieldError(fieldKey, label, label + "不能为空"));
                }
                continue;
            }

            switch (type) {
                case "number" -> validateNumber(field, fieldKey, label, raw, errors);
                case "select", "radio" -> validateSingleOption(field, fieldKey, label, raw, errors);
                case "checkbox" -> validateMultiOption(field, fieldKey, label, raw, errors);
                case "date" -> validateDate(fieldKey, label, raw, errors);
                case "switch" -> {
                    // 开关仅接受布尔/可解析布尔, 不做强制格式报错
                }
                default -> validateText(field, fieldKey, label, raw, errors);
            }

            // 正则校验(文本类字段)
            String regex = text(field, "regex");
            if (regex != null && !regex.isBlank() && raw instanceof String s && !s.isBlank()) {
                if (!s.matches(regex)) {
                    errors.add(new FormFieldError(fieldKey, label, label + "格式不正确"));
                }
            }
        }
        return errors;
    }

    /**
     * 把提交数据按字段顺序拼接为冗余检索文本(写入 form_data.search_text)。
     */
    public String buildSearchText(String configJson, Map<String, Object> data) {
        JsonNode fields = extractFields(configJson);
        StringBuilder sb = new StringBuilder();
        if (fields != null && fields.isArray()) {
            for (JsonNode field : fields) {
                String key = text(field, "field");
                if (key == null || data == null) {
                    continue;
                }
                Object v = data.get(key);
                if (v == null) {
                    continue;
                }
                if (v instanceof Collection<?> c) {
                    sb.append(String.join(" ", c.stream().map(String::valueOf).toList())).append(' ');
                } else {
                    sb.append(v).append(' ');
                }
            }
        }
        if (sb.length() == 0 && data != null) {
            // 兜底: 无 Schema 时拼接全部值
            data.values().forEach(v -> {
                if (v != null) sb.append(v).append(' ');
            });
        }
        String text = sb.toString().trim();
        return text.length() > 2000 ? text.substring(0, 2000) : text;
    }

    // ---------------- 内部校验 ----------------

    private void validateText(JsonNode field, String key, String label, Object raw, List<FormFieldError> errors) {
        String value = String.valueOf(raw);
        int maxLength = field.path("maxLength").asInt(0);
        if (maxLength > 0 && value.length() > maxLength) {
            errors.add(new FormFieldError(key, label, label + "长度不能超过 " + maxLength + " 个字符"));
        }
    }

    private void validateNumber(JsonNode field, String key, String label, Object raw, List<FormFieldError> errors) {
        Double num = toDouble(raw);
        if (num == null) {
            errors.add(new FormFieldError(key, label, label + "必须为数字"));
            return;
        }
        double min = field.path("min").asDouble(Double.NaN);
        double max = field.path("max").asDouble(Double.NaN);
        if (!Double.isNaN(min) && num < min) {
            errors.add(new FormFieldError(key, label, label + "不能小于 " + min));
        }
        if (!Double.isNaN(max) && num > max) {
            errors.add(new FormFieldError(key, label, label + "不能大于 " + max));
        }
    }

    private void validateSingleOption(JsonNode field, String key, String label, Object raw, List<FormFieldError> errors) {
        String value = String.valueOf(raw);
        JsonNode options = field.get("options");
        if (options == null || !options.isArray()) {
            return;
        }
        boolean valid = false;
        for (JsonNode opt : options) {
            if (value.equals(text(opt, "value"))) {
                valid = true;
                break;
            }
        }
        if (!valid) {
            errors.add(new FormFieldError(key, label, label + "选项值非法"));
        }
    }

    private void validateMultiOption(JsonNode field, String key, String label, Object raw, List<FormFieldError> errors) {
        JsonNode options = field.get("options");
        if (options == null || !options.isArray()) {
            return;
        }
        List<String> allowed = new ArrayList<>();
        for (JsonNode opt : options) {
            allowed.add(text(opt, "value"));
        }
        Collection<?> values = raw instanceof Collection<?> c ? c : List.of(String.valueOf(raw).split(","));
        for (Object v : values) {
            if (v == null || !allowed.contains(String.valueOf(v))) {
                errors.add(new FormFieldError(key, label, label + "包含非法选项: " + v));
                break;
            }
        }
    }

    private void validateDate(String key, String label, Object raw, List<FormFieldError> errors) {
        String value = String.valueOf(raw).trim();
        try {
            LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            errors.add(new FormFieldError(key, label, label + "日期格式应为 yyyy-MM-dd"));
        }
    }

    // ---------------- 工具方法 ----------------

    private JsonNode extractFields(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(configJson);
            // 兼容两种结构: {fields:[...]} 或历史冒烟数据 {"fieldsConfig":{"fields":[...]}}
            JsonNode fields = root.get("fields");
            if (fields == null && root.has("fieldsConfig")) {
                fields = root.get("fieldsConfig").get("fields");
            }
            return fields;
        } catch (Exception e) {
            log.warn("表单 configJson 解析失败, 跳过 Schema 校验: {}", e.getMessage());
            return null;
        }
    }

    private boolean isEmpty(Object raw) {
        if (raw == null) {
            return true;
        }
        if (raw instanceof String s) {
            return s.isBlank();
        }
        if (raw instanceof Collection<?> c) {
            return c.isEmpty();
        }
        return false;
    }

    private Double toDouble(Object raw) {
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            return null;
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

    /** 供 Service 把 dataJson 解析为 Map */
    @SuppressWarnings("unchecked")
    public Map<String, Object> parseDataJson(String dataJson) {
        if (dataJson == null || dataJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(dataJson, Map.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("表单数据 JSON 格式不正确: " + e.getMessage(), e);
        }
    }

    /** 规范化序列化(保持字段顺序) */
    public String toJson(Map<String, Object> data) {
        try {
            return MAPPER.writeValueAsString(data);
        } catch (Exception e) {
            throw new IllegalStateException("表单数据序列化失败", e);
        }
    }

    /** 遍历字段(供前端/导出复用) */
    public List<JsonNode> listFields(String configJson) {
        List<JsonNode> list = new ArrayList<>();
        JsonNode fields = extractFields(configJson);
        if (fields != null && fields.isArray()) {
            fields.forEach(list::add);
        }
        return list;
    }
}
