package com.cmpp.business.form.xlist.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.form.mapper.FormDefMapper;
import com.cmpp.business.form.validator.FormDataValidator;
import com.cmpp.business.form.xlist.entity.FormListConfig;
import com.cmpp.business.form.xlist.entity.FormListConfigVersion;
import com.cmpp.business.form.xlist.mapper.FormListConfigMapper;
import com.cmpp.business.form.xlist.mapper.FormListConfigVersionMapper;
import com.cmpp.business.form.xlist.service.FormListConfigService;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * XList 列表视图配置服务实现。
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 忠实旧系统操作链:
 *  - 设计时 ListConfigAction: saveListConfig(新增/更新+版本)、copyListConfig、delListConfig、getListManage;
 *  - 运行时 XListAction: render 配置下发、data(default/sql/url/service/bak)、runScript 服务端脚本注入;
 *  - 旧 ListConfig.getConfig() 运行时清洗(移除设计时/脚本字段, 按钮去 script, 控件 sql 数据源转选项)。
 * 实现层加固(不改变业务语义): node_id 显式隔离、default 走 form_data JSON 白名单参数化、
 * sql 强制只读 SELECT 且服务端追加 limit、url 仅 http(s)、Rhino 脚本异常降级不阻断取数。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FormListConfigServiceImpl implements FormListConfigService {

    private final FormListConfigMapper listConfigMapper;
    private final FormListConfigVersionMapper versionMapper;
    private final FormDefMapper formDefMapper;
    private final FormDataMapper formDataMapper;
    private final FormDataValidator formDataValidator;
    private final JdbcTemplate jdbcTemplate;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 运行时下发时需要从设计器配置中剥离的字段(复刻旧 ListConfig.getConfig) */
    private static final Set<String> RUNTIME_STRIP_KEYS = new HashSet<>(Arrays.asList(
            "myTemplate", "template", "headInject", "bodyInject", "extOnReadyJs",
            "serverInject", "sql", "filter", "customSearchHTML"));

    /** sql 数据源禁止出现的写/DDL 关键字(词边界, 防多语句与写操作) */
    private static final Pattern SQL_FORBIDDEN = Pattern.compile(
            "\\b(insert|update|delete|drop|alter|truncate|create|grant|revoke|replace|merge|call|exec|execute|union|into|information_schema|mysql\\.)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SQL_ORDER_BY = Pattern.compile("\\border\\s+by\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SQL_LIMIT = Pattern.compile("\\blimit\\b", Pattern.CASE_INSENSITIVE);

    /** default 数据源允许直接作为列名的固定字段(其余按 data_json 路径提取) */
    private static final Set<String> FIXED_COLUMNS = new HashSet<>(Arrays.asList(
            "id", "bizKey", "status", "createTime", "updateTime", "nodeId", "formId"));

    // ============================ 设计时 CRUD ============================

    @Override
    public PageResult<FormListConfig> page(long pageNum, long pageSize, Long nodeId, Long formId, String keyword) {
        Page<FormListConfig> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<FormListConfig> qw = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            qw.eq(FormListConfig::getNodeId, nodeId);
        }
        if (formId != null) {
            qw.eq(FormListConfig::getFormId, formId);
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.like(FormListConfig::getListName, keyword.trim());
        }
        qw.orderByDesc(FormListConfig::getUpdateTime);
        listConfigMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    @Override
    public FormListConfig detail(Long id) {
        FormListConfig cfg = listConfigMapper.selectById(id);
        if (cfg == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "列表视图配置不存在: " + id);
        }
        return cfg;
    }

    @Override
    public Long create(FormListConfig config) {
        validateConfig(config);
        FormDef form = formDefMapper.selectById(config.getFormId());
        if (form == null) {
            throw new BusinessException(ResultCode.FORM_NOT_FOUND);
        }
        if (config.getNodeId() == null) {
            config.setNodeId(form.getNodeId());
        }
        if (config.getListName() == null || config.getListName().isBlank()) {
            config.setListName(form.getFormName() + "-列表");
        }
        if (config.getSourceType() == null || config.getSourceType().isBlank()) {
            config.setSourceType("default");
        }
        config.setVersion(1);
        config.setStatus(config.getStatus() == null ? 1 : config.getStatus());
        listConfigMapper.insert(config);
        writeVersion(config, 1);
        return config.getId();
    }

    @Override
    public Long update(FormListConfig config) {
        if (config.getId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "更新时 id 不能为空");
        }
        FormListConfig old = detail(config.getId());
        validateConfig(config);
        // 节点/表单归属不允许在更新时漂移(类租户隔离)
        config.setNodeId(old.getNodeId());
        config.setFormId(old.getFormId());
        int newVersion = (old.getVersion() == null ? 1 : old.getVersion()) + 1;
        config.setVersion(newVersion);
        listConfigMapper.updateById(config);
        writeVersion(config, newVersion);
        return config.getId();
    }

    @Override
    public void delete(Long id) {
        detail(id);
        // 旧 delListConfig 仅删主表; 版本快照保留供审计/追溯
        listConfigMapper.deleteById(id);
    }

    @Override
    public Long copy(Long id) {
        FormListConfig src = detail(id);
        FormListConfig copy = new FormListConfig();
        copy.setNodeId(src.getNodeId());
        copy.setFormId(src.getFormId());
        copy.setListName(src.getListName() + "_copy");
        copy.setSourceType(src.getSourceType());
        copy.setConfigJson(src.getConfigJson());
        copy.setStatus(1);
        copy.setVersion(1);
        listConfigMapper.insert(copy);
        writeVersion(copy, 1);
        return copy.getId();
    }

    @Override
    public List<FormListConfigVersion> versions(Long id) {
        detail(id);
        LambdaQueryWrapper<FormListConfigVersion> qw = new LambdaQueryWrapper<>();
        qw.eq(FormListConfigVersion::getListConfigId, id).orderByDesc(FormListConfigVersion::getVersionNo);
        return versionMapper.selectList(qw);
    }

    @Override
    public void rollback(Long id, Long versionId) {
        FormListConfig cfg = detail(id);
        FormListConfigVersion ver = versionMapper.selectById(versionId);
        if (ver == null || !id.equals(ver.getListConfigId())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "版本不存在或不属于该列表配置");
        }
        int newVersion = (cfg.getVersion() == null ? 1 : cfg.getVersion()) + 1;
        cfg.setConfigJson(ver.getConfigJson());
        // 回滚后以快照内 sourceType 为准
        try {
            JsonNode node = MAPPER.readTree(ver.getConfigJson());
            JsonNode st = node.get("sourceType");
            if (st != null && !st.asText().isBlank()) {
                cfg.setSourceType(st.asText());
            }
        } catch (Exception ignore) {
            // 快照非法 JSON 时保留原 sourceType
        }
        cfg.setVersion(newVersion);
        listConfigMapper.updateById(cfg);
        writeVersion(cfg, newVersion);
    }

    // ============================ 运行时配置下发 ============================

    @Override
    public Map<String, Object> runtimeConfig(Long id) {
        FormListConfig cfg = detail(id);
        Map<String, Object> config = parseConfigMap(cfg.getConfigJson());
        List<String> warnings = new ArrayList<>();

        // 1) 剥离设计时/服务端字段(复刻旧 ListConfig.getConfig)
        for (String key : RUNTIME_STRIP_KEYS) {
            config.remove(key);
        }
        // 2) 自定义按钮移除服务端脚本(script 不下发浏览器)
        Object buttons = config.get("buttons");
        if (buttons instanceof Map<?, ?> btnMap && btnMap.get("ext") instanceof List<?> extList) {
            for (Object o : extList) {
                if (o instanceof Map<?, ?> b) {
                    ((Map<String, Object>) b).remove("script");
                }
            }
        }
        // 3) 搜索项控件的 sql 数据源: 执行只读 SQL 转 [value,text] 选项(复刻 proccessSqlDatasource)
        convertSqlDataSource(config.get("search"), warnings);
        convertSqlDataSource(config.get("searchSvr"), warnings);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("listId", cfg.getId());
        result.put("formId", cfg.getFormId());
        result.put("nodeId", cfg.getNodeId());
        result.put("listName", cfg.getListName());
        result.put("sourceType", cfg.getSourceType());
        result.put("config", config);
        if (!warnings.isEmpty()) {
            result.put("warnings", warnings);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private void convertSqlDataSource(Object searchArr, List<String> warnings) {
        if (!(searchArr instanceof List<?> list)) {
            return;
        }
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> item)) {
                continue;
            }
            Object dst = item.get("dataSourceType");
            Object ds = item.get("dataSource");
            if ("sql".equalsIgnoreCase(String.valueOf(dst)) && ds instanceof String sql && !sql.isBlank()) {
                try {
                    List<Map<String, Object>> rows = executeReadOnlySql(sql, 100);
                    List<List<Object>> options = new ArrayList<>();
                    for (Map<String, Object> row : rows) {
                        List<Object> pair = new ArrayList<>();
                        Object value = row.get("value");
                        Object text = row.get("text");
                        pair.add(value == null ? "" : value.toString());
                        pair.add(text == null ? "" : text.toString());
                        options.add(pair);
                    }
                    ((Map<String, Object>) item).put("dataSource", options);
                } catch (Exception e) {
                    warnings.add("搜索项 SQL 数据源转换失败, 已保留原值: " + e.getMessage());
                }
            }
        }
    }

    // ============================ 运行时取数 ============================

    @Override
    public Map<String, Object> fetchData(Long id, Map<String, Object> query, boolean publicEntry) {
        FormListConfig cfg = detail(id);
        Map<String, Object> config = parseConfigMap(cfg.getConfigJson());
        String sourceType = cfg.getSourceType() == null ? "default" : cfg.getSourceType();

        int pageNum = intVal(query.get("pageNum"), 1);
        int pageSize = intVal(query.get("pageSize"), 20);
        // 兼容旧 XList start/limit(偏移量)
        Integer start = query.get("start") == null ? null : intVal(query.get("start"), -1);
        Integer limit = query.get("limit") == null ? null : intVal(query.get("limit"), -1);
        int offset;
        int size;
        if (start != null && start >= 0 && limit != null && limit > 0) {
            offset = start;
            size = limit;
        } else {
            offset = (pageNum - 1) * pageSize;
            size = pageSize;
        }

        List<Map<String, Object>> rows;
        long total;
        List<String> warnings = new ArrayList<>();
        switch (sourceType) {
            case "sql" -> {
                String sql = String.valueOf(config.getOrDefault("sql", ""));
                Map<String, Object> page = fetchBySql(sql, offset, size);
                rows = (List<Map<String, Object>>) page.get("rows");
                total = (long) page.get("total");
            }
            case "url" -> {
                String url = String.valueOf(config.getOrDefault("url", ""));
                Map<String, Object> page = fetchByUrl(url, offset, size);
                rows = (List<Map<String, Object>>) page.get("rows");
                total = (long) page.get("total");
            }
            default -> {
                Map<String, Object> page = fetchByFormData(cfg, config, query, offset, size);
                rows = (List<Map<String, Object>>) page.get("rows");
                total = (long) page.get("total");
            }
        }

        // 服务端脚本注入(旧 serverScript): 配置了 serverInject 则 Rhino 原地二次处理 data
        Object serverInject = config.get("serverInject");
        if (serverInject instanceof String script && !script.isBlank()) {
            try {
                List<String> ids = extractStringList(query.get("ids"));
                rows = executeServerScript(script, rows, ids, cfg.getNodeId(), cfg.getFormId(), cfg.getId());
            } catch (Exception e) {
                log.warn("XList serverInject 执行失败 listId={}: {}", id, e.getMessage());
                warnings.add("服务端脚本执行失败, 已返回原始数据: " + e.getMessage());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("listId", cfg.getId());
        result.put("sourceType", sourceType);
        result.put("pageNum", pageNum);
        result.put("pageSize", size);
        result.put("total", total);
        result.put("rows", rows);
        result.put("publicEntry", publicEntry);
        if (!warnings.isEmpty()) {
            result.put("warnings", warnings);
        }
        return result;
    }

    /** default 数据源: 查 form_data.data_json, 字段白名单 + JSON_EXTRACT 参数化 + 多字段排序 */
    private Map<String, Object> fetchByFormData(FormListConfig cfg, Map<String, Object> config,
                                                 Map<String, Object> query, int offset, int size) {
        FormDef form = formDefMapper.selectById(cfg.getFormId());
        if (form == null) {
            throw new BusinessException(ResultCode.FORM_NOT_FOUND);
        }
        Set<String> allowed = new HashSet<>(FIXED_COLUMNS);
        try {
            for (JsonNode f : formDataValidator.listFields(form.getConfigJson())) {
                JsonNode key = f.get("field");
                if (key != null && !key.asText().isBlank()) {
                    allowed.add(key.asText());
                }
            }
        } catch (Exception e) {
            log.warn("解析表单字段白名单失败 formId={}: {}", form.getId(), e.getMessage());
        }

        QueryWrapper<FormData> qw = new QueryWrapper<>();
        qw.eq("form_id", cfg.getFormId());
        qw.eq("node_id", cfg.getNodeId());

        // 关键字(旧 q/fd): 冗余检索文本 + data_json 模糊
        String keyword = query.get("keyword") == null ? null : String.valueOf(query.get("keyword")).trim();
        if (keyword != null && !keyword.isEmpty()) {
            qw.and(w -> w.like("search_text", keyword).or().like("data_json", keyword));
        }

        // wheres: [{field,op,value,andor}]
        List<Map<String, Object>> wheres = extractMapList(query.get("wheres"));
        if (!wheres.isEmpty()) {
            qw.and(outer -> {
                for (int i = 0; i < wheres.size(); i++) {
                    Map<String, Object> c = wheres.get(i);
                    if (i == 0) {
                        applyWhereCondition(outer, c, allowed);
                    } else {
                        String andor = String.valueOf(c.getOrDefault("andor", "and"));
                        if ("or".equalsIgnoreCase(andor)) {
                            outer.or(nested -> applyWhereCondition(nested, c, allowed));
                        } else {
                            outer.and(nested -> applyWhereCondition(nested, c, allowed));
                        }
                    }
                }
            });
        }

        // sorts: [{field,order}] 多字段, 白名单后拼接(标识符安全)
        List<Map<String, Object>> sorts = extractMapList(query.get("sorts"));
        StringBuilder orderSql = new StringBuilder();
        for (Map<String, Object> s : sorts) {
            String field = String.valueOf(s.getOrDefault("field", ""));
            if (!allowed.contains(field)) {
                continue;
            }
            String dir = "desc".equalsIgnoreCase(String.valueOf(s.get("order"))) ? "DESC" : "ASC";
            orderSql.append(resolveColumn(field, allowed)).append(' ').append(dir).append(',');
        }
        if (orderSql.length() > 0) {
            orderSql.deleteCharAt(orderSql.length() - 1);
            qw.last("ORDER BY " + orderSql + ", id DESC");
        } else {
            qw.orderByDesc("id");
        }

        Page<FormData> page = new Page<>(offset / size + 1, size);
        formDataMapper.selectPage(page, qw);

        List<Map<String, Object>> rows = new ArrayList<>();
        for (FormData fd : page.getRecords()) {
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
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", page.getTotal());
        return result;
    }

    /** 把单个条件应用到 QueryWrapper(字段白名单 + 值参数化) */
    private void applyWhereCondition(QueryWrapper<FormData> w, Map<String, Object> c, Set<String> allowed) {
        String field = String.valueOf(c.getOrDefault("field", ""));
        if (!allowed.contains(field)) {
            return;
        }
        String col = resolveColumn(field, allowed);
        String op = String.valueOf(c.getOrDefault("op", "=")).trim().toLowerCase();
        Object value = c.get("value");
        switch (op) {
            case "like" -> w.apply(col + " LIKE {0}", "%" + value + "%");
            case "not like" -> w.apply(col + " NOT LIKE {0}", "%" + value + "%");
            case ">" -> w.apply(col + " > {0}", value);
            case ">=" -> w.apply(col + " >= {0}", value);
            case "<" -> w.apply(col + " < {0}", value);
            case "<=" -> w.apply(col + " <= {0}", value);
            case "<>", "!=" -> w.apply(col + " <> {0}", value);
            default -> w.apply(col + " = {0}", value);
        }
    }

    /** 白名单字段 -> 安全 SQL 列片段(固定列直取, 业务字段走 JSON_EXTRACT) */
    private String resolveColumn(String field, Set<String> allowed) {
        if (!allowed.contains(field)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "非法排序/过滤字段: " + field);
        }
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

    /** sql 数据源: 强制只读 SELECT, 服务端追加 limit(旧设计器禁止 order by/limit) */
    private Map<String, Object> fetchBySql(String rawSql, int offset, int size) {
        String sql = validateReadOnlySql(rawSql);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) AS cnt FROM (" + sql + ") AS _xlist_sub", Long.class);
        String dataSql = sql + " LIMIT " + Math.max(offset, 0) + "," + Math.max(size, 1);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(dataSql);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", total == null ? 0L : total);
        return result;
    }

    /** 只读 SQL 校验: 仅单条 SELECT, 禁写/DDL/多语句/order by/limit */
    private String validateReadOnlySql(String rawSql) {
        if (rawSql == null || rawSql.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "自定义 SQL 不能为空");
        }
        String sql = rawSql.trim();
        while (sql.endsWith(";")) {
            sql = sql.substring(0, sql.length() - 1).trim();
        }
        if (!sql.toLowerCase().startsWith("select")) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "自定义 SQL 仅允许 SELECT 查询");
        }
        if (sql.contains(";")) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "禁止多语句执行");
        }
        if (SQL_FORBIDDEN.matcher(sql).find()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "SQL 包含禁止的写/DDL/系统库关键字");
        }
        if (SQL_ORDER_BY.matcher(sql).find() || SQL_LIMIT.matcher(sql).find()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "自定义 SQL 不允许包含 order by / limit, 由列表服务统一注入排序与分页");
        }
        return sql;
    }

    /** 控件 sql 数据源选项(只读, 最多 100 行) */
    private List<Map<String, Object>> executeReadOnlySql(String rawSql, int maxRows) {
        String sql = validateReadOnlySql(rawSql);
        return jdbcTemplate.queryForList(sql + " LIMIT " + maxRows);
    }

    /** url 数据源: 服务端 HTTP GET, 兼容数组或 {rows/data/records/list/items} 包裹, 内存分页 */
    private Map<String, Object> fetchByUrl(String url, int offset, int size) {
        if (url == null || url.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "数据源 URL 不能为空");
        }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "URL 格式非法: " + e.getMessage());
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "仅允许 http/https 数据源");
        }
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).GET().build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new BusinessException(ResultCode.ERROR, "外部数据源 HTTP 状态码: " + resp.statusCode());
            }
            JsonNode root = MAPPER.readTree(resp.body());
            JsonNode arr = root.isArray() ? root
                    : firstArray(root, "rows", "data", "records", "list", "items");
            if (arr == null) {
                throw new BusinessException(ResultCode.ERROR, "外部数据源返回中未找到数组(支持数组或 rows/data/records/list/items)");
            }
            List<Map<String, Object>> all = new ArrayList<>();
            for (JsonNode item : arr) {
                all.add(MAPPER.convertValue(item, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {}));
            }
            long total = all.size();
            int from = Math.min(Math.max(offset, 0), all.size());
            int to = Math.min(from + Math.max(size, 1), all.size());
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("rows", all.subList(from, to));
            result.put("total", total);
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("XList url 数据源拉取失败 url={}: {}", url, e.getMessage());
            throw new BusinessException(ResultCode.ERROR, "外部数据源拉取失败: " + e.getMessage());
        }
    }

    private JsonNode firstArray(JsonNode root, String... keys) {
        for (String k : keys) {
            JsonNode n = root.get(k);
            if (n != null && n.isArray()) {
                return n;
            }
        }
        return null;
    }

    // ============================ 服务端脚本注入 ============================

    @Override
    public Map<String, Object> runScript(Long id, Map<String, Object> body) {
        FormListConfig cfg = detail(id);
        Map<String, Object> config = parseConfigMap(cfg.getConfigJson());
        String script = String.valueOf(config.getOrDefault("serverInject", ""));
        if (script.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "该列表未配置服务端脚本(serverInject)");
        }
        List<Map<String, Object>> data;
        Object dataObj = body.get("data");
        if (dataObj instanceof List<?> list) {
            data = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    data.add((Map<String, Object>) m);
                }
            }
        } else {
            Map<String, Object> page = fetchData(id, body, false);
            data = (List<Map<String, Object>>) page.get("rows");
        }
        List<String> ids = extractStringList(body.get("ids"));
        long t0 = System.currentTimeMillis();
        List<Map<String, Object>> out = executeServerScript(script, data, ids, cfg.getNodeId(), cfg.getFormId(), cfg.getId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("data", out);
        result.put("total", out.size());
        result.put("costMs", System.currentTimeMillis() - t0);
        return result;
    }

    /**
     * Rhino 执行旧 serverInject 脚本。脚本内可访问 data(行数组, 原地修改)、ids、nodeId/formId/listId;
     * 包装函数末尾 return data, 若脚本显式返回新数组则覆盖。异常向上抛由调用方决定降级或报错。
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> executeServerScript(String script, List<Map<String, Object>> data,
                                                           List<String> ids, Long nodeId, Long formId, Long listId) {
        Context cx = Context.enter();
        try {
            cx.setOptimizationLevel(-1);
            Scriptable scope = cx.initStandardObjects();
            ScriptableObject.putProperty(scope, "data", Context.javaToJS(data, scope));
            ScriptableObject.putProperty(scope, "ids", Context.javaToJS(ids, scope));
            ScriptableObject.putProperty(scope, "nodeId", nodeId);
            ScriptableObject.putProperty(scope, "formId", formId);
            ScriptableObject.putProperty(scope, "listId", listId);
            String wrapped = "(function(data,ids,nodeId,formId,listId){\n" + script
                    + "\n;return data;})(data,ids,nodeId,formId,listId);";
            Object res = cx.evaluateString(scope, wrapped, "xlist-server-inject", 1, null);
            Object converted = Context.jsToJava(res, Object.class);
            if (converted instanceof List<?> list) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Object o : list) {
                    if (o instanceof Map<?, ?> m) {
                        out.add((Map<String, Object>) m);
                    }
                }
                return out;
            }
            return data;
        } finally {
            Context.exit();
        }
    }

    // ============================ 辅助 ============================

    private void validateConfig(FormListConfig config) {
        if (config.getFormId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "formId 不能为空");
        }
        if (config.getConfigJson() == null || config.getConfigJson().isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "configJson 不能为空");
        }
        try {
            MAPPER.readTree(config.getConfigJson());
        } catch (Exception e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "configJson 不是合法 JSON: " + e.getMessage());
        }
        String st = config.getSourceType();
        if (st != null && !st.isBlank() && !Set.of("default", "sql", "url").contains(st)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "sourceType 仅支持 default/sql/url");
        }
    }

    private void writeVersion(FormListConfig cfg, int versionNo) {
        FormListConfigVersion ver = new FormListConfigVersion();
        ver.setNodeId(cfg.getNodeId());
        ver.setListConfigId(cfg.getId());
        ver.setVersionNo(versionNo);
        ver.setConfigJson(cfg.getConfigJson());
        ver.setCreateBy(currentUserId());
        ver.setCreateTime(LocalDateTime.now());
        versionMapper.insert(ver);
    }

    private Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseConfigMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(json, Map.class);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "configJson 解析失败: " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractMapList(Object obj) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (obj == null) {
            return out;
        }
        if (obj instanceof String s && !s.isBlank()) {
            try {
                obj = MAPPER.readValue(s, List.class);
            } catch (Exception ignore) {
                return out;
            }
        }
        if (obj instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    out.add((Map<String, Object>) m);
                }
            }
        }
        return out;
    }

    private List<String> extractStringList(Object obj) {
        List<String> out = new ArrayList<>();
        if (obj instanceof List<?> list) {
            for (Object o : list) {
                if (o != null) {
                    out.add(String.valueOf(o));
                }
            }
        }
        return out;
    }

    private int intVal(Object o, int dflt) {
        if (o == null) {
            return dflt;
        }
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return dflt;
        }
    }
}
