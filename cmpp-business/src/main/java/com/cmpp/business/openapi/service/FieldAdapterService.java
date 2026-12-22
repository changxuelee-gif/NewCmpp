package com.cmpp.business.openapi.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.xlist.service.FormListConfigService;
import com.cmpp.business.openapi.entity.OpenFieldAdapter;
import com.cmpp.business.openapi.mapper.OpenFieldAdapterMapper;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;

/**
 * 开放接口字段适配器服务(阶段14a · 保真旧 XAdapterAction + AdapterService)。
 *
 * <p>旧系统节点环境配置 docFieldAdapterCfg/columnFieldAdapterCfg =
 * {@code {sysFormId, localFormId, listId, map:{外部字段:内部字段}}}, AdapterService 提供:
 * 入参字段/查询/排序的"外部→内部"转换, 出参数据的"内部→外部"转换(reverseMap)。
 * 本服务把该能力落库为 open_field_adapter, 并复用阶段13b XList 运行时取数。</p>
 *
 * <p>开发者: licx 2026-12 全新重构; 算法语义与旧 AdapterService 保持一致(id 特殊保留、无映射字段去除)。</p>
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FieldAdapterService {

    private final OpenFieldAdapterMapper adapterMapper;
    private final FormListConfigService formListConfigService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // ==================== 管理端 CRUD ====================

    public PageResult<OpenFieldAdapter> page(long pageNum, long pageSize, Long nodeId,
                                             String keyword, String adapterType) {
        LambdaQueryWrapper<OpenFieldAdapter> w = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            w.eq(OpenFieldAdapter::getNodeId, nodeId);
        }
        if (StringUtils.hasText(adapterType)) {
            w.eq(OpenFieldAdapter::getAdapterType, adapterType);
        }
        if (StringUtils.hasText(keyword)) {
            w.and(q -> q.like(OpenFieldAdapter::getAdapterName, keyword)
                    .or().like(OpenFieldAdapter::getAdapterCode, keyword)
                    .or().like(OpenFieldAdapter::getRemark, keyword));
        }
        w.orderByDesc(OpenFieldAdapter::getId);
        return PageResult.of(adapterMapper.selectPage(new Page<>(pageNum, pageSize), w));
    }

    public OpenFieldAdapter detail(Long id) {
        OpenFieldAdapter a = adapterMapper.selectById(id);
        if (a == null) {
            throw new IllegalArgumentException("字段适配器不存在: " + id);
        }
        return a;
    }

    public Long create(OpenFieldAdapter body) {
        validate(body);
        if (!StringUtils.hasText(body.getAdapterCode())) {
            throw new IllegalArgumentException("适配器编码不能为空");
        }
        if (!StringUtils.hasText(body.getAdapterName())) {
            throw new IllegalArgumentException("适配器名称不能为空");
        }
        Long dup = adapterMapper.selectCount(new LambdaQueryWrapper<OpenFieldAdapter>()
                .eq(OpenFieldAdapter::getNodeId, body.getNodeId())
                .eq(OpenFieldAdapter::getAdapterCode, body.getAdapterCode()));
        if (dup != null && dup > 0) {
            throw new IllegalArgumentException("该节点下适配器编码已存在: " + body.getAdapterCode());
        }
        body.setId(null);
        if (!StringUtils.hasText(body.getAdapterType())) {
            body.setAdapterType("custom");
        }
        if (body.getStatus() == null) {
            body.setStatus(1);
        }
        adapterMapper.insert(body);
        return body.getId();
    }

    public void update(Long id, OpenFieldAdapter body) {
        OpenFieldAdapter exist = detail(id);
        // 更新为部分字段提交: nodeId 不可变, 未传时以库内归属补齐, 避免 validate 误判"nodeId 不能为空"
        if (body.getNodeId() == null) {
            body.setNodeId(exist.getNodeId());
        }
        validate(body);
        if (StringUtils.hasText(body.getAdapterName())) {
            exist.setAdapterName(body.getAdapterName());
        }
        if (StringUtils.hasText(body.getAdapterType())) {
            exist.setAdapterType(body.getAdapterType());
        }
        if (body.getSysFormId() != null) {
            exist.setSysFormId(body.getSysFormId());
        }
        if (body.getLocalFormId() != null) {
            exist.setLocalFormId(body.getLocalFormId());
        }
        if (body.getListId() != null) {
            exist.setListId(body.getListId());
        }
        if (body.getFieldMap() != null) {
            exist.setFieldMap(body.getFieldMap());
        }
        if (body.getInScriptKey() != null) {
            exist.setInScriptKey(body.getInScriptKey());
        }
        if (body.getStatus() != null) {
            exist.setStatus(body.getStatus());
        }
        if (body.getRemark() != null) {
            exist.setRemark(body.getRemark());
        }
        adapterMapper.updateById(exist);
    }

    public void delete(Long id) {
        detail(id);
        adapterMapper.deleteById(id);
    }

    private void validate(OpenFieldAdapter body) {
        if (body == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        if (body.getNodeId() == null) {
            throw new IllegalArgumentException("nodeId 不能为空(节点类租户隔离)");
        }
        if (StringUtils.hasText(body.getFieldMap())) {
            try {
                Map<?, ?> m = objectMapper.readValue(body.getFieldMap(), Map.class);
                for (Object v : m.values()) {
                    if (v != null && !(v instanceof String)) {
                        throw new IllegalArgumentException("fieldMap 值必须为字符串(外部字段->内部字段)");
                    }
                }
            } catch (IllegalArgumentException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalArgumentException("fieldMap 不是合法 JSON 对象: " + e.getMessage());
            }
        }
        if (body.getStatus() != null && (body.getStatus() < 0 || body.getStatus() > 1)) {
            throw new IllegalArgumentException("status 只能为 0 或 1");
        }
    }

    // ==================== 保真转换算法(复刻旧 AdapterService) ====================

    /** 入参字段列表 外部->内部; id 保留; 无映射字段去除(旧 getInAdapterFd) */
    public static String adaptInFields(String fd, Map<String, String> fieldMap) {
        if (!StringUtils.hasText(fd)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String raw : fd.split(",")) {
            String f = raw == null ? "" : raw.trim();
            if (f.isEmpty()) {
                continue;
            }
            if ("id".equals(f)) {
                sb.append("id,");
            } else {
                String mapped = fieldMap == null ? null : fieldMap.get(f);
                if (StringUtils.hasText(mapped)) {
                    sb.append(mapped.trim()).append(",");
                }
            }
        }
        return sb.length() == 0 ? "" : sb.substring(0, sb.length() - 1);
    }

    /** 查询条件 "value:field,..." 外部->内部; id 保留; 无映射去除(旧 getInAdapterQ) */
    public static String adaptInQuery(String q, Map<String, String> fieldMap) {
        if (!StringUtils.hasText(q)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String raw : q.split(",")) {
            String seg = raw == null ? "" : raw.trim();
            if (seg.isEmpty()) {
                continue;
            }
            int idx = seg.indexOf(':');
            if (idx <= 0 || idx == seg.length() - 1) {
                continue;
            }
            String value = seg.substring(0, idx).trim();
            String field = seg.substring(idx + 1).trim();
            if ("id".equals(field)) {
                sb.append(value).append(":id,");
            } else {
                String mapped = fieldMap == null ? null : fieldMap.get(field);
                if (StringUtils.hasText(mapped)) {
                    sb.append(value).append(":").append(mapped.trim()).append(",");
                }
            }
        }
        return sb.length() == 0 ? "" : sb.substring(0, sb.length() - 1);
    }

    /** 排序 JSON 数组 [{field,order}] 外部->内部; id 保留; 无映射移除(旧 getInAdapterSort) */
    public String adaptInSort(String sortJson, Map<String, String> fieldMap) {
        if (!StringUtils.hasText(sortJson)) {
            return "";
        }
        try {
            List<Map<String, Object>> arr = objectMapper.readValue(sortJson,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));
            for (int i = arr.size() - 1; i >= 0; i--) {
                Map<String, Object> item = arr.get(i);
                Object fObj = item.get("field");
                String field = fObj == null ? "" : fObj.toString();
                if ("id".equals(field)) {
                    continue;
                }
                String mapped = fieldMap == null ? null : fieldMap.get(field);
                if (StringUtils.hasText(mapped)) {
                    item.put("field", mapped.trim());
                } else {
                    arr.remove(i);
                }
            }
            return objectMapper.writeValueAsString(arr);
        } catch (Exception e) {
            throw new IllegalArgumentException("sort 不是合法 JSON 数组: " + e.getMessage());
        }
    }

    /** 出参 {totalCount,data:[{内部字段:值}]} 内部->外部(reverseMap, 旧 getOutAdapterData) */
    public String adaptOutData(String dataJson, Map<String, String> fieldMap) {
        if (!StringUtils.hasText(dataJson)) {
            return dataJson;
        }
        try {
            Map<String, Object> root = objectMapper.readValue(dataJson, Map.class);
            Object dataObj = root.get("data");
            if (dataObj instanceof List<?> list && !list.isEmpty()) {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Object o : list) {
                    if (o instanceof Map<?, ?> m) {
                        rows.add((Map<String, Object>) m);
                    }
                }
                mapRowsOut(rows, fieldMap);
                root.put("data", rows);
            }
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalArgumentException("出参 data 不是合法 JSON: " + e.getMessage());
        }
    }

    /** 逐行把内部 key 替换为外部 key(反转映射); id 保留; 复刻旧 reverseMap+逐行 put/remove */
    private List<Map<String, Object>> mapRowsOut(List<Map<String, Object>> rows, Map<String, String> fieldMap) {
        if (fieldMap == null || fieldMap.isEmpty()) {
            return rows;
        }
        Map<String, String> reverse = new HashMap<>();
        for (Map.Entry<String, String> e : fieldMap.entrySet()) {
            if (StringUtils.hasText(e.getValue())) {
                reverse.put(e.getValue().trim(), e.getKey());
            }
        }
        for (Map<String, Object> row : rows) {
            List<String> keys = new ArrayList<>(row.keySet());
            for (String key : keys) {
                if ("id".equals(key)) {
                    continue;
                }
                String external = reverse.get(key);
                if (StringUtils.hasText(external)) {
                    Object value = row.get(key);
                    row.put(external, value);
                    row.remove(key);
                }
            }
        }
        return rows;
    }

    /** 管理端在线测试: direction=inFields/inQuery/inSort/outData */
    public Map<String, Object> transform(Map<String, Object> body) {
        if (body == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        Map<String, String> fieldMap = resolveFieldMap(body);
        String direction = String.valueOf(body.getOrDefault("direction", "inFields"));
        String value = body.get("value") == null ? "" : String.valueOf(body.get("value"));
        Object result;
        switch (direction) {
            case "inFields" -> result = adaptInFields(value, fieldMap);
            case "inQuery" -> result = adaptInQuery(value, fieldMap);
            case "inSort" -> result = adaptInSort(value, fieldMap);
            case "outData" -> result = adaptOutData(value, fieldMap);
            default -> throw new IllegalArgumentException("不支持的 direction: " + direction);
        }
        return Map.of("direction", direction, "result", result);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> resolveFieldMap(Map<String, Object> body) {
        Object adapterId = body.get("adapterId");
        if (adapterId != null && StringUtils.hasText(String.valueOf(adapterId))) {
            OpenFieldAdapter a = detail(Long.valueOf(String.valueOf(adapterId)));
            return parseFieldMap(a.getFieldMap());
        }
        Object fm = body.get("fieldMap");
        if (fm instanceof Map<?, ?> m) {
            Map<String, String> r = new HashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                r.put(String.valueOf(e.getKey()), e.getValue() == null ? "" : String.valueOf(e.getValue()));
            }
            return r;
        }
        if (fm instanceof String s && StringUtils.hasText(s)) {
            return parseFieldMap(s);
        }
        return new HashMap<>();
    }

    private Map<String, String> parseFieldMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("fieldMap 不是合法 JSON: " + e.getMessage());
        }
    }

    // ==================== 运行时 ====================

    /**
     * 适配器运行时取数: 配置了 listId 则复用阶段13b XList 取数并做出参字段映射;
     * 未配置 listId 时仅返回适配器元数据(字段转换可走 /transform)。
     */
    public Map<String, Object> invokeAdapter(Long adapterId, Map<String, Object> query) {
        OpenFieldAdapter adapter = detail(adapterId);
        if (adapter.getStatus() == null || adapter.getStatus() != 1) {
            throw new IllegalStateException("字段适配器已停用: " + adapter.getAdapterName());
        }
        Map<String, String> fieldMap = parseFieldMap(adapter.getFieldMap());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("adapterId", adapter.getId());
        result.put("adapterCode", adapter.getAdapterCode());
        result.put("adapterName", adapter.getAdapterName());

        if (adapter.getListId() != null) {
            Map<String, Object> data = formListConfigService.fetchData(adapter.getListId(), query, true);
            Object rowsObj = data.get("rows");
            if (rowsObj instanceof List<?> rows && !rows.isEmpty()) {
                List<Map<String, Object>> rowMaps = new ArrayList<>();
                for (Object o : rows) {
                    if (o instanceof Map<?, ?> m) {
                        rowMaps.add((Map<String, Object>) m);
                    }
                }
                mapRowsOut(rowMaps, fieldMap);
                data.put("rows", rowMaps);
            }
            result.put("data", data);
        } else {
            result.put("note", "未配置 listId, 仅提供字段映射转换; 请在适配器中绑定阶段13b XList 列表");
        }
        return result;
    }

    /** 开放接口运行时出参适配(供 OpenApiRuntimeService 调用); 异常不阻断主流程 */
    public Object applyOutAdapter(Long adapterId, Object payload) {
        if (adapterId == null || payload == null) {
            return payload;
        }
        try {
            OpenFieldAdapter adapter = detail(adapterId);
            Map<String, String> fieldMap = parseFieldMap(adapter.getFieldMap());
            if (fieldMap.isEmpty()) {
                return payload;
            }
            if (payload instanceof Map<?, ?> map) {
                Map<String, Object> root = (Map<String, Object>) map;
                Object rows = root.get("rows");
                if (rows instanceof List<?> list) {
                    List<Map<String, Object>> rowMaps = new ArrayList<>();
                    for (Object o : list) {
                        if (o instanceof Map<?, ?> m) {
                            rowMaps.add((Map<String, Object>) m);
                        }
                    }
                    mapRowsOut(rowMaps, fieldMap);
                    root.put("rows", rowMaps);
                    return root;
                }
                Object data = root.get("data");
                if (data instanceof List<?> list) {
                    List<Map<String, Object>> rowMaps = new ArrayList<>();
                    for (Object o : list) {
                        if (o instanceof Map<?, ?> m) {
                            rowMaps.add((Map<String, Object>) m);
                        }
                    }
                    mapRowsOut(rowMaps, fieldMap);
                    root.put("data", rowMaps);
                    return root;
                }
            } else if (payload instanceof List<?> list) {
                List<Map<String, Object>> rowMaps = new ArrayList<>();
                for (Object o : list) {
                    if (o instanceof Map<?, ?> m) {
                        rowMaps.add((Map<String, Object>) m);
                    }
                }
                return mapRowsOut(rowMaps, fieldMap);
            }
            return payload;
        } catch (Exception e) {
            log.warn("[14a] 出参字段适配失败 adapterId={}: {}", adapterId, e.getMessage());
            return payload;
        }
    }
}
