package com.cmpp.business.runtimecompat.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.form.mapper.FormDefMapper;
import com.cmpp.business.form.validator.FormDataValidator;
import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.cmpp.business.runtimecompat.dto.DataProviderQuery;
import com.cmpp.business.runtimecompat.entity.DataProviderCallLog;
import com.cmpp.business.runtimecompat.mapper.DataProviderCallLogMapper;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 旧 DataProviderAction 兼容服务(阶段14b)。
 *
 * <p>旧系统 {@code /runtime/dataProvider.jhtml} 经 noAuthorityStack 完全匿名, execute() 直接拼
 * {@code select fields from frm_{formId} where ... order by ... limit}(仅弱防护拦 update/insert/delete 关键词),
 * from=service 走 SearchPlugin; getDataById 走 Form2Plugin; 响应 {totalCount,data} 支持 JSONP。</p>
 *
 * <p>新系统实现层现代化(业务语义与调用形态保持):</p>
 * <ul>
 *   <li>无 frm_* 物理表, 统一映射 form_data.data_json, 字段白名单 + JSON_EXTRACT 参数化;</li>
 *   <li>旧裸 where/sorts 片段做安全解析(字段白名单、操作符白名单、值参数化、危险结构拦截), 不直接拼接 SQL;</li>
 *   <li>nodeId 兼容雪花/node_code/old_id; formId 兼容 form_def.id/form_code/table_name;</li>
 *   <li>保留 from=db/service、fields、q、start、limit、callback、ext 与 {totalCount,data} 响应结构;</li>
 *   <li>每次调用落 data_provider_call_log 审计(匿名也记录 IP/参数摘要/耗时/成败)。</li>
 * </ul>
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataProviderCompatService {

    private final FormDefMapper formDefMapper;
    private final FormDataMapper formDataMapper;
    private final FormDataValidator formDataValidator;
    private final NodeEnvService nodeEnvService;
    private final DataProviderCallLogMapper callLogMapper;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 固定列(与阶段13b XList default 源一致) */
    private static final Set<String> FIXED_COLUMNS = new HashSet<>(Arrays.asList(
            "id", "bizKey", "status", "createTime", "updateTime", "nodeId", "formId"));

    /** 旧 where 结构层危险关键字(字符串字面量已先占位, 不会误伤值内容) */
    private static final Pattern DANGER_STRUCT = Pattern.compile(
            ";|--|/\\*|\\*/|\\bunion\\b|\\bselect\\b|\\binsert\\b|\\bupdate\\b|\\bdelete\\b|\\bdrop\\b|" +
            "\\balter\\b|\\bcreate\\b|\\bsleep\\s*\\(|information_schema|into\\s+outfile|\\bload_file\\b",
            Pattern.CASE_INSENSITIVE);

    /** 条件段: 字段 操作符 值 */
    private static final Pattern CONDITION = Pattern.compile(
            "^([A-Za-z_][A-Za-z0-9_]*)\\s*(>=|<=|<>|!=|=|>|<|like)\\s*(.+)$", Pattern.CASE_INSENSITIVE);

    /** 排序段: 字段 [asc|desc] */
    private static final Pattern SORT_ITEM = Pattern.compile(
            "^([A-Za-z_][A-Za-z0-9_]*)(?:\\s+(asc|desc))?$", Pattern.CASE_INSENSITIVE);

    /** 字符串字面量(单/双引号), 提取后占位 */
    private static final Pattern STRING_LITERAL = Pattern.compile("'([^'\\\\]|\\\\.)*'|\"([^\"\\\\]|\\\\.)*\"");

    @Value("${cmpp.dataprovider.max-limit:1000}")
    private int maxLimit;

    @Value("${cmpp.dataprovider.default-db-limit:200}")
    private int defaultDbLimit;

    /** 查询结果: totalCount + data 行数组 */
    public Map<String, Object> query(DataProviderQuery q, String clientIp) {
        long startMs = System.currentTimeMillis();
        Long nodeId = null;
        Long formId = null;
        String error = null;
        int total = 0;
        try {
            nodeId = resolveNodeId(q.getNodeId());
            if (nodeId == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "nodeId 不能为空且必须为已存在节点");
            }
            if (q.getFields() == null || q.getFields().isBlank()) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "未指定需要返回的字段(fields)");
            }
            FormDef form = resolveForm(nodeId, q.getFormId());
            formId = form.getId();

            boolean fromDb = "db".equalsIgnoreCase(q.getFrom());
            int limit = q.getLimit() == null ? 0 : q.getLimit();
            if (!fromDb && limit <= 0) {
                // 忠实旧 DataProviderAction: from=service 时 limit 必填且不能为 0
                throw new BusinessException(ResultCode.PARAM_ERROR, "from=service 时 limit 不能为空不能为0");
            }
            if (limit <= 0) {
                // 旧 from=db 无 limit 会全表返回; 新系统强制保护上限, 避免拖库
                limit = defaultDbLimit;
            }
            limit = Math.min(limit, maxLimit);
            int offset = q.getStart() == null || q.getStart() < 0 ? 0 : q.getStart();

            Set<String> allowed = allowedFields(form);
            QueryWrapper<FormData> qw = new QueryWrapper<>();
            qw.eq("form_id", form.getId());
            qw.eq("node_id", nodeId);

            // 关键字 q(旧 service 搜索): 冗余检索文本 + data_json 模糊
            String keyword = q.getQ() == null ? null : q.getQ().trim();
            if (keyword != null && !keyword.isEmpty()) {
                qw.and(w -> w.like("search_text", keyword).or().like("data_json", keyword));
            }

            // 旧裸 where 安全解析
            applyWhere(qw, q.getWhere(), allowed);
            // 旧裸 sorts 安全解析
            applySorts(qw, q.getSorts(), allowed);

            Page<FormData> page = new Page<>(offset / limit + 1, limit);
            formDataMapper.selectPage(page, qw);
            total = (int) page.getTotal();

            List<Map<String, Object>> rows = new ArrayList<>();
            for (FormData fd : page.getRecords()) {
                Map<String, Object> row = expandRow(fd);
                rows.add(pickFields(row, q.getFields(), allowed));
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("totalCount", page.getTotal());
            result.put("data", rows);
            return result;
        } catch (BusinessException be) {
            error = be.getMessage();
            throw be;
        } catch (Exception e) {
            error = e.getMessage();
            log.warn("[阶段14b] DataProvider 查询失败 node={} form={}: {}", q.getNodeId(), q.getFormId(), e.getMessage());
            throw new BusinessException(ResultCode.PARAM_ERROR, "DataProvider 查询失败: " + e.getMessage());
        } finally {
            audit(nodeId, formId, q, total, System.currentTimeMillis() - startMs, clientIp, error);
        }
    }

    /** getDataById: 按数据主键查单条(兼容 form_data.id 与 biz_key) */
    public Map<String, Object> getById(DataProviderQuery q, String clientIp) {
        long startMs = System.currentTimeMillis();
        Long nodeId = null;
        Long formId = null;
        String error = null;
        try {
            nodeId = resolveNodeId(q.getNodeId());
            if (nodeId == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "nodeId 不能为空且必须为已存在节点");
            }
            if (q.getDataId() == null || q.getDataId().isBlank()) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "dataId 不能为空不能为0");
            }
            FormDef form = resolveForm(nodeId, q.getFormId());
            formId = form.getId();

            FormData fd = null;
            Long dataId = parseLong(q.getDataId());
            if (dataId != null) {
                fd = formDataMapper.selectOne(new QueryWrapper<FormData>()
                        .eq("id", dataId).eq("form_id", form.getId()).eq("node_id", nodeId).last("LIMIT 1"));
            }
            if (fd == null) {
                // 兼容旧数据主键迁移到 biz_key
                fd = formDataMapper.selectOne(new QueryWrapper<FormData>()
                        .eq("biz_key", q.getDataId().trim()).eq("form_id", form.getId())
                        .eq("node_id", nodeId).last("LIMIT 1"));
            }
            if (fd == null) {
                return new LinkedHashMap<>();
            }
            return expandRow(fd);
        } catch (BusinessException be) {
            error = be.getMessage();
            throw be;
        } catch (Exception e) {
            error = e.getMessage();
            throw new BusinessException(ResultCode.PARAM_ERROR, "getDataById 失败: " + e.getMessage());
        } finally {
            audit(nodeId, formId, q, 1, System.currentTimeMillis() - startMs, clientIp, error);
        }
    }

    // ============================ 内部方法 ============================

    private Long resolveNodeId(String raw) {
        Long input = parseLong(raw);
        if (input == null) {
            return null;
        }
        return nodeEnvService.resolveNodeId(input);
    }

    /** formId 兼容: 新雪花 id → form_code(旧 formId) → table_name=frm_xxx */
    private FormDef resolveForm(Long nodeId, String rawFormId) {
        if (rawFormId == null || rawFormId.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "formId 不能为空不能为0");
        }
        Long fid = parseLong(rawFormId);
        if (fid != null) {
            FormDef f = formDefMapper.selectById(fid);
            if (f != null) {
                return f;
            }
        }
        // form_code 存旧 formId 字符串(阶段5/13b 迁移映射)
        FormDef f = formDefMapper.selectOne(new QueryWrapper<FormDef>()
                .eq("form_code", rawFormId.trim())
                .eq(nodeId != null, "node_id", nodeId)
                .last("LIMIT 1"));
        if (f == null) {
            f = formDefMapper.selectOne(new QueryWrapper<FormDef>()
                    .eq("form_code", rawFormId.trim()).last("LIMIT 1"));
        }
        if (f == null) {
            // 旧物理表名 frm_{formId}
            f = formDefMapper.selectOne(new QueryWrapper<FormDef>()
                    .eq("table_name", "frm_" + rawFormId.trim()).last("LIMIT 1"));
        }
        if (f == null) {
            throw new BusinessException(ResultCode.FORM_NOT_FOUND, "表单不存在或尚未迁移: formId=" + rawFormId);
        }
        return f;
    }

    private Set<String> allowedFields(FormDef form) {
        Set<String> allowed = new HashSet<>(FIXED_COLUMNS);
        try {
            for (JsonNode field : formDataValidator.listFields(form.getConfigJson())) {
                JsonNode key = field.get("field");
                if (key != null && !key.asText().isBlank()) {
                    allowed.add(key.asText());
                }
            }
        } catch (Exception e) {
            log.warn("[阶段14b] 解析表单字段白名单失败 formId={}: {}", form.getId(), e.getMessage());
        }
        return allowed;
    }

    /** 旧裸 where 安全解析为参数化 QueryWrapper */
    private void applyWhere(QueryWrapper<FormData> qw, String rawWhere, Set<String> allowed) {
        if (rawWhere == null || rawWhere.isBlank()) {
            return;
        }
        // 1) 字符串字面量占位, 避免值内 and/or/危险词误判
        List<String> literals = new ArrayList<>();
        Matcher lm = STRING_LITERAL.matcher(rawWhere);
        StringBuilder struct = new StringBuilder();
        while (lm.find()) {
            literals.add(lm.group().substring(1, lm.group().length() - 1));
            lm.appendReplacement(struct, "?");
        }
        lm.appendTail(struct);
        String structure = struct.toString();

        // 2) 结构层危险关键字拦截
        if (DANGER_STRUCT.matcher(structure).find()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "存在不安全的 SQL 结构, 已拒绝: " + rawWhere);
        }

        // 3) 按 and/or 切分条件段
        List<String> parts = new ArrayList<>();
        List<String> connectors = new ArrayList<>();
        Matcher split = Pattern.compile("\\s+\\b(and|or)\\b\\s+", Pattern.CASE_INSENSITIVE).matcher(structure);
        int last = 0;
        while (split.find()) {
            parts.add(structure.substring(last, split.start()).trim());
            connectors.add(split.group(1).toLowerCase());
            last = split.end();
        }
        parts.add(structure.substring(last).trim());

        qw.and(outer -> {
            int litIdx = 0;
            for (int i = 0; i < parts.size(); i++) {
                String seg = parts.get(i);
                if (seg.isEmpty()) {
                    continue;
                }
                Matcher cm = CONDITION.matcher(seg);
                if (!cm.matches()) {
                    throw new BusinessException(ResultCode.PARAM_ERROR, "无法解析 where 条件段: " + seg);
                }
                String field = cm.group(1);
                String op = cm.group(2).toLowerCase();
                String valueRaw = cm.group(3).trim();
                if (!allowed.contains(field)) {
                    throw new BusinessException(ResultCode.PARAM_ERROR, "非法过滤字段(不在表单字段白名单): " + field);
                }
                Object value = convertValue(valueRaw, literals, litIdx);
                litIdx += countPlaceholders(valueRaw);
                String col = resolveColumn(field);
                if (i == 0) {
                    applyCondition(outer, col, op, value);
                } else if ("or".equals(connectors.get(i - 1))) {
                    outer.or(n -> applyCondition(n, col, op, value));
                } else {
                    outer.and(n -> applyCondition(n, col, op, value));
                }
            }
        });
    }

    private void applyCondition(QueryWrapper<FormData> w, String col, String op, Object value) {
        switch (op) {
            case "like" -> w.apply(col + " LIKE {0}", "%" + value + "%");
            case ">=" -> w.apply(col + " >= {0}", value);
            case "<=" -> w.apply(col + " <= {0}", value);
            case "<>", "!=" -> w.apply(col + " <> {0}", value);
            case ">" -> w.apply(col + " > {0}", value);
            case "<" -> w.apply(col + " < {0}", value);
            default -> w.apply(col + " = {0}", value);
        }
    }

    /** 排序: 支持裸 "id desc,title asc" 与 JSON 数组 [{field,order}] */
    private void applySorts(QueryWrapper<FormData> qw, String rawSorts, Set<String> allowed) {
        if (rawSorts == null || rawSorts.isBlank()) {
            qw.orderByDesc("id");
            return;
        }
        List<String[]> items = new ArrayList<>();
        String trimmed = rawSorts.trim();
        if (trimmed.startsWith("[")) {
            try {
                JsonNode arr = MAPPER.readTree(trimmed);
                for (JsonNode n : arr) {
                    String f = n.path("field").asText("");
                    String o = n.path("order").asText("asc");
                    if (!f.isEmpty()) {
                        items.add(new String[]{f, o});
                    }
                }
            } catch (Exception e) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "sorts JSON 解析失败: " + e.getMessage());
            }
        } else {
            for (String seg : trimmed.split(",")) {
                Matcher m = SORT_ITEM.matcher(seg.trim());
                if (m.matches()) {
                    items.add(new String[]{m.group(1), m.group(2) == null ? "asc" : m.group(2)});
                }
            }
        }
        StringBuilder orderSql = new StringBuilder();
        for (String[] it : items) {
            String field = it[0];
            if (!allowed.contains(field)) {
                continue;
            }
            String dir = "desc".equalsIgnoreCase(it[1]) ? "DESC" : "ASC";
            orderSql.append(resolveColumn(field)).append(' ').append(dir).append(',');
        }
        if (orderSql.length() > 0) {
            orderSql.deleteCharAt(orderSql.length() - 1);
            qw.last("ORDER BY " + orderSql + ", id DESC");
        } else {
            qw.orderByDesc("id");
        }
    }

    /** 白名单字段 -> 安全 SQL 列(固定列直取, 业务字段 JSON_EXTRACT) */
    private String resolveColumn(String field) {
        if (FIXED_COLUMNS.contains(field)) {
            return switch (field) {
                case "bizKey" -> "biz_key";
                case "createTime" -> "create_time";
                case "updateTime" -> "update_time";
                case "nodeId" -> "node_id";
                case "formId" -> "form_id";
                default -> field;
            };
        }
        return "JSON_UNQUOTE(JSON_EXTRACT(data_json,'$." + field + "'))";
    }

    /** 展开 form_data 行: 固定列 + data_json 业务字段 */
    private Map<String, Object> expandRow(FormData fd) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", fd.getId());
        row.put("bizKey", fd.getBizKey());
        row.put("status", fd.getStatus());
        row.put("createTime", fd.getCreateTime());
        row.put("updateTime", fd.getUpdateTime());
        if (fd.getDataJson() != null && !fd.getDataJson().isBlank()) {
            try {
                JsonNode node = MAPPER.readTree(fd.getDataJson());
                node.fields().forEachRemaining(e -> {
                    JsonNode v = e.getValue();
                    row.put(e.getKey(), v.isValueNode() ? v.asText() : MAPPER.convertValue(v, Object.class));
                });
            } catch (Exception ignore) {
                row.put("dataJson", fd.getDataJson());
            }
        }
        return row;
    }

    /** 按请求 fields 裁剪输出列; id 始终保留; * 或空=全部 */
    private Map<String, Object> pickFields(Map<String, Object> row, String fields, Set<String> allowed) {
        if (fields == null || fields.isBlank() || "*".equals(fields.trim())) {
            return row;
        }
        Set<String> wanted = new LinkedHashSet<>();
        for (String f : fields.split(",")) {
            String t = f.trim();
            if (!t.isEmpty() && allowed.contains(t)) {
                wanted.add(t);
            }
        }
        wanted.add("id");
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : wanted) {
            if (row.containsKey(k)) {
                out.put(k, row.get(k));
            }
        }
        return out;
    }

    /** 把条件值转换为参数: 占位符还原为字面量, 数字转数值, 其余字符串 */
    private Object convertValue(String valueRaw, List<String> literals, int litIdx) {
        if ("?".equals(valueRaw.trim())) {
            return literals.get(Math.min(litIdx, literals.size() - 1));
        }
        String v = valueRaw.trim();
        if ((v.startsWith("'") && v.endsWith("'")) || (v.startsWith("\"") && v.endsWith("\""))) {
            v = v.substring(1, v.length() - 1);
        }
        if ("null".equalsIgnoreCase(v)) {
            return null;
        }
        if (v.matches("-?\\d+")) {
            try {
                return Long.parseLong(v);
            } catch (NumberFormatException ignore) {
                return v;
            }
        }
        if (v.matches("-?\\d+\\.\\d+")) {
            return Double.parseDouble(v);
        }
        return v;
    }

    private int countPlaceholders(String valueRaw) {
        int c = 0;
        for (int i = 0; i < valueRaw.length(); i++) {
            if (valueRaw.charAt(i) == '?') {
                c++;
            }
        }
        return c;
    }

    private Long parseLong(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void audit(Long nodeId, Long formId, DataProviderQuery q, int total, long costMs,
                       String clientIp, String error) {
        try {
            DataProviderCallLog log = new DataProviderCallLog();
            log.setId(IdWorker.getId());
            log.setNodeId(nodeId);
            log.setFormId(formId);
            log.setFromSource(q.getFrom());
            log.setFields(truncate(q.getFields(), 1000));
            log.setWhereClause(truncate(q.getWhere(), 2000));
            log.setQ(truncate(q.getQ(), 500));
            log.setStartOffset(q.getStart());
            log.setLimitSize(q.getLimit());
            log.setTotalCount((long) total);
            log.setCostMs(costMs);
            log.setClientIp(clientIp);
            log.setSuccess(error == null ? 1 : 0);
            log.setErrorMsg(truncate(error, 1000));
            log.setCreateTime(LocalDateTime.now());
            callLogMapper.insert(log);
        } catch (Exception e) {
            log.warn("[阶段14b] DataProvider 审计写入失败: {}", e.getMessage());
        }
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
