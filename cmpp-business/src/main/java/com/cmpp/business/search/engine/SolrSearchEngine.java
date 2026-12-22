package com.cmpp.business.search.engine;

import com.cmpp.business.search.entity.SearchDocument;
import com.cmpp.business.search.entity.SearchIndex;
import com.cmpp.business.search.mapper.SearchIndexMapper;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Solr 物理搜索引擎(阶段 10d)。
 * <p>
 * 开发者: licx 2026-12 全新重构。实现 9b-5a 预留的 {@link SearchEngine} SPI,
 * 由 {@code SearchIndexServiceImpl} 按 {@code engine=SOLR} 自动选中(与 LOCAL 引擎并存)。
 * </p>
 * <p>
 * 忠实旧 {@code SearchService_V3} 的操作语义, 但用 Solr HTTP REST 替代 SolrJ:
 * <ul>
 *   <li>查询: {@code GET /solr/{collection}/select?wt=json&q=...&fl=...&sort=...&start=...&rows=...};</li>
 *   <li>写入: {@code POST /solr/{collection}/update?wt=json&commitWithin=...} (JSON 文档数组);</li>
 *   <li>删除: update 体 {@code {"delete":["id1",...]}};</li>
 *   <li>健康: {@code GET /solr/admin/info/system?wt=json}。</li>
 * </ul>
 * 集合名 = {@code collectionPrefix + index.coreName}(默认无前缀, 兼容旧 V3 nodeName_ 前缀)。
 * 节点级 {@code search_host} 优先于全局基址(对齐旧节点 public/privateSearchHosts)。
 * </p>
 * <p>
 * 降级策略: 未启用或 Solr 不可达时, {@link #search} 返回带 message 的空页(运行时不打断、
 * 设计时可诊断); {@link #upsert}/{@link #deleteByBiz} 在未启用时抛业务异常或静默跳过,
 * 由 Service 层重建/表单钩子捕获(与旧系统"推 Solr 失败仅记录日志"一致)。
 * </p>
 */
@Slf4j
@Component
public class SolrSearchEngine implements SearchEngine {

    private final SolrSearchProperties props;
    private final SearchIndexMapper indexMapper;
    private final HttpClient httpClient;
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 排序字段白名单: 新系统字段 -> Solr 字段(防注入, 排序值仅允许白名单)。 */
    private static final Map<String, String> SORT_WHITELIST = Map.of(
            "id", "id",
            "title", "title",
            "createtime", "create_time",
            "create_time", "create_time"
    );

    public SolrSearchEngine(SolrSearchProperties props, SearchIndexMapper indexMapper) {
        this.props = props;
        this.indexMapper = indexMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()))
                .build();
    }

    @Override
    public String engineCode() {
        return "SOLR";
    }

    // ============================ 健康检查 / 状态 ============================

    @Override
    public boolean ping() {
        if (!props.isEnabled()) {
            return false;
        }
        try {
            HttpResponse<String> resp = httpGet(trimSlash(props.getDefaultBaseUrl()) + "/admin/info/system?wt=json");
            if (resp.statusCode() != 200) {
                return false;
            }
            JsonNode root = JSON.readTree(resp.body());
            return root.path("responseHeader").path("status").asInt(-1) == 0;
        } catch (Exception e) {
            log.warn("[SOLR] ping 失败: {}", e.getMessage());
            return false;
        }
    }

    /** 设计时状态端点使用: 开关/基址/可达性/延迟/版本(不回显口令)。 */
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", props.isEnabled());
        m.put("defaultBaseUrl", props.getDefaultBaseUrl());
        m.put("zkHost", props.getZkHost());
        m.put("collectionPrefix", props.getCollectionPrefix());
        m.put("reachable", false);
        m.put("pingMs", -1L);
        m.put("version", null);
        if (!props.isEnabled()) {
            m.put("message", "SOLR 引擎默认关闭(cmpp.search.solr.enabled=false)；启用并配置可达 Solr 后生效。");
            return m;
        }
        long t0 = System.currentTimeMillis();
        try {
            HttpResponse<String> resp = httpGet(trimSlash(props.getDefaultBaseUrl()) + "/admin/info/system?wt=json");
            long cost = System.currentTimeMillis() - t0;
            m.put("pingMs", cost);
            if (resp.statusCode() == 200) {
                JsonNode root = JSON.readTree(resp.body());
                int st = root.path("responseHeader").path("status").asInt(-1);
                if (st == 0) {
                    m.put("reachable", true);
                    JsonNode lucene = root.path("lucene");
                    String version = lucene.path("solr-spec-version").asText(null);
                    if (version == null || version.isBlank()) {
                        version = root.path("system").path("solr-spec-version").asText(null);
                    }
                    m.put("version", version);
                } else {
                    m.put("message", "Solr 返回 status=" + st);
                }
            } else {
                m.put("message", "Solr HTTP " + resp.statusCode());
            }
        } catch (Exception e) {
            m.put("message", "无法连接 Solr: " + e.getMessage());
        }
        return m;
    }

    // ============================ 查询 ============================

    @Override
    public SearchPage search(SearchQuery q) {
        long pageNum = Math.max(q.getPageNum(), 1);
        long pageSize = Math.min(Math.max(q.getPageSize(), 1), 1000);
        if (!props.isEnabled()) {
            return withMessage(SearchPage.empty(pageNum, pageSize),
                    "SOLR 搜索引擎未启用(cmpp.search.solr.enabled=false)；当前可使用 LOCAL 本地引擎，或部署 Solr 后开启。");
        }
        if (q.getIndexId() == null) {
            return withMessage(SearchPage.empty(pageNum, pageSize), "SOLR 查询缺少 indexId");
        }
        SearchIndex idx = indexMapper.selectById(q.getIndexId());
        if (idx == null) {
            return withMessage(SearchPage.empty(pageNum, pageSize), "搜索索引台账不存在: " + q.getIndexId());
        }
        String base = resolveBaseUrl(idx);
        String collection = resolveCollection(idx);
        try {
            String url = buildSelectUrl(base, collection, q, pageNum, pageSize);
            HttpResponse<String> resp = httpGet(url);
            if (resp.statusCode() != 200) {
                throw new IllegalStateException("Solr HTTP " + resp.statusCode() + ": " + truncate(resp.body(), 200));
            }
            JsonNode root = JSON.readTree(resp.body());
            JsonNode response = root.path("response");
            long numFound = response.path("numFound").asLong(0L);
            List<SearchHit> hits = new ArrayList<>();
            for (JsonNode doc : response.path("docs")) {
                hits.add(toHit(doc, q.getFields()));
            }
            return new SearchPage(hits, numFound, pageNum, pageSize);
        } catch (Exception e) {
            log.warn("[SOLR] 查询失败 collection={}: {}", collection, e.getMessage());
            return withMessage(SearchPage.empty(pageNum, pageSize), "SOLR 查询失败: " + e.getMessage());
        }
    }

    private String buildSelectUrl(String base, String collection, SearchQuery q, long pageNum, long pageSize) {
        StringBuilder url = new StringBuilder(trimSlash(base));
        url.append('/').append(enc(collection)).append("/select?wt=json");
        // q: 空 -> *:*; 含冒号视为原生 Solr 查询; 否则用 edismax 在 title/content_text 上检索(中文友好)
        String keyword = q.getKeyword() == null ? "" : q.getKeyword().trim();
        String qParam;
        if (keyword.isEmpty()) {
            qParam = "*:*";
        } else if (keyword.contains(":")) {
            qParam = keyword;
        } else {
            qParam = "{!edismax qf='title^2 content_text' pf='title' mm='100%'}" + keyword;
        }
        url.append("&q=").append(enc(qParam));
        // fl
        String fl;
        if (q.getFields() != null && !q.getFields().isEmpty()) {
            fl = String.join(",", q.getFields());
        } else {
            fl = "id,title,content_text,score";
        }
        url.append("&fl=").append(enc(fl));
        // sort: 白名单 + 方向, 默认 score desc,id desc
        String sortField = q.getSortField() == null ? "" : q.getSortField().trim().toLowerCase();
        String solrField = SORT_WHITELIST.get(sortField);
        if (solrField != null) {
            String order = "asc".equalsIgnoreCase(q.getSortOrder()) ? "asc" : "desc";
            url.append("&sort=").append(enc(solrField + " " + order));
        } else {
            url.append("&sort=").append(enc("score desc,id desc"));
        }
        url.append("&start=").append((pageNum - 1) * pageSize);
        url.append("&rows=").append(pageSize);
        return url.toString();
    }

    private SearchHit toHit(JsonNode doc, List<String> fields) {
        Long bizId = null;
        String idText = text(doc, "id");
        if (idText != null && !idText.isBlank()) {
            try {
                bizId = Long.parseLong(idText.trim());
            } catch (NumberFormatException ignored) {
                bizId = null;
            }
        }
        String title = text(doc, "title");
        String content = text(doc, "content_text");
        if (content != null && content.length() > 300) {
            content = content.substring(0, 300);
        }
        Float score = doc.has("score") && doc.get("score").isNumber() ? (float) doc.get("score").asDouble() : null;
        Map<String, Object> fieldMap;
        try {
            fieldMap = JSON.convertValue(doc, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            fieldMap = new LinkedHashMap<>();
        }
        if (fields != null && !fields.isEmpty()) {
            Map<String, Object> filtered = new LinkedHashMap<>();
            for (String f : fields) {
                if (fieldMap.containsKey(f)) {
                    filtered.put(f, fieldMap.get(f));
                }
            }
            fieldMap = filtered;
        }
        return new SearchHit(bizId, title, content, fieldMap);
    }

    // ============================ 写入 / 删除 ============================

    @Override
    public void upsert(SearchIndex index, SearchDocument doc) {
        if (!props.isEnabled()) {
            throw new BusinessException(ResultCode.ERROR,
                    "SOLR 引擎未启用(cmpp.search.solr.enabled=false)，无法写入外部 Solr；请改用 LOCAL 引擎或开启 SOLR。");
        }
        String base = resolveBaseUrl(index);
        String collection = resolveCollection(index);
        Map<String, Object> solrDoc = new LinkedHashMap<>();
        solrDoc.put("id", String.valueOf(doc.getBizId()));
        solrDoc.put("title", nz(doc.getTitle()));
        solrDoc.put("content_text", nz(doc.getContentText()));
        solrDoc.put("biz_type", index.getBizType());
        solrDoc.put("node_id", index.getNodeId() == null ? null : String.valueOf(index.getNodeId()));
        solrDoc.put("form_id", index.getFormId() == null ? null : String.valueOf(index.getFormId()));
        solrDoc.put("fields_json", nz(doc.getFieldsJson()));
        solrDoc.put("create_time", LocalDateTime.now().toString());
        String body;
        try {
            body = JSON.writeValueAsString(List.of(solrDoc));
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "SOLR 文档序列化失败: " + e.getMessage());
        }
        String url = trimSlash(base) + "/" + enc(collection) + "/update?wt=json&commitWithin=" + props.getCommitWithinMs();
        HttpResponse<String> resp = postJson(url, body);
        if (resp.statusCode() != 200) {
            throw new BusinessException(ResultCode.ERROR, "SOLR 写入失败 HTTP " + resp.statusCode() + ": " + truncate(resp.body(), 200));
        }
        checkSolrHeader(resp.body(), "写入");
    }

    @Override
    public void deleteByBiz(SearchIndex index, Collection<Long> bizIds) {
        if (bizIds == null || bizIds.isEmpty()) {
            return;
        }
        if (!props.isEnabled()) {
            // 未启用外部 Solr 时本就无外部索引可删, 静默跳过(表单删除钩子不被噪音日志打断)
            log.debug("[SOLR] 引擎未启用, 跳过删除 index={} bizIds={}", index.getCoreName(), bizIds.size());
            return;
        }
        String base = resolveBaseUrl(index);
        String collection = resolveCollection(index);
        List<String> ids = bizIds.stream().map(String::valueOf).toList();
        Map<String, Object> bodyMap = new LinkedHashMap<>();
        bodyMap.put("delete", ids);
        String body;
        try {
            body = JSON.writeValueAsString(bodyMap);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "SOLR 删除请求序列化失败: " + e.getMessage());
        }
        String url = trimSlash(base) + "/" + enc(collection) + "/update?wt=json&commitWithin=" + props.getCommitWithinMs();
        HttpResponse<String> resp = postJson(url, body);
        if (resp.statusCode() != 200) {
            throw new BusinessException(ResultCode.ERROR, "SOLR 删除失败 HTTP " + resp.statusCode() + ": " + truncate(resp.body(), 200));
        }
        checkSolrHeader(resp.body(), "删除");
    }

    private void checkSolrHeader(String body, String action) {
        try {
            JsonNode root = JSON.readTree(body);
            int st = root.path("responseHeader").path("status").asInt(-1);
            if (st != 0) {
                throw new BusinessException(ResultCode.ERROR, "SOLR " + action + "返回错误 status=" + st + ": " + truncate(body, 200));
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "SOLR " + action + "响应解析失败: " + e.getMessage());
        }
    }

    // ============================ 工具 ============================

    /** 节点级 searchHost 优先(对齐旧 public/privateSearchHosts), 否则全局基址; 自动补 http 前缀。 */
    private String resolveBaseUrl(SearchIndex idx) {
        String host = idx.getSearchHost();
        if (host != null && !host.isBlank()) {
            String h = host.trim();
            if (!h.startsWith("http://") && !h.startsWith("https://")) {
                h = "http://" + h;
            }
            return trimSlash(h);
        }
        return trimSlash(props.getDefaultBaseUrl());
    }

    /** 集合名 = 可选前缀 + coreName(默认无前缀)。 */
    private String resolveCollection(SearchIndex idx) {
        String prefix = props.getCollectionPrefix() == null ? "" : props.getCollectionPrefix().trim();
        return prefix + idx.getCoreName();
    }

    private HttpResponse<String> httpGet(String url) throws java.io.IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(props.getReadTimeoutMs()))
                .GET();
        applyAuth(b);
        return httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postJson(String url, String body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(props.getReadTimeoutMs()))
                    .header("Content-Type", "application/json;charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            applyAuth(b);
            return httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "SOLR HTTP 请求异常: " + e.getMessage());
        }
    }

    private void applyAuth(HttpRequest.Builder b) {
        if (props.getUsername() != null && !props.getUsername().isBlank()) {
            String token = Base64.getEncoder().encodeToString(
                    (props.getUsername() + ":" + (props.getPassword() == null ? "" : props.getPassword())).getBytes(StandardCharsets.UTF_8));
            b.header("Authorization", "Basic " + token);
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isArray() && v.size() > 0) {
            return v.get(0).asText();
        }
        return v.asText();
    }

    private SearchPage withMessage(SearchPage page, String message) {
        page.setMessage(message);
        return page;
    }

    private String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    private String trimSlash(String s) {
        if (s == null) {
            return "";
        }
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private String nz(String s) {
        return s == null ? "" : s;
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
