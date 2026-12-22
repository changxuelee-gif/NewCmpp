package com.cmpp.business.search.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.content.entity.Content;
import com.cmpp.business.content.mapper.ContentMapper;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.form.mapper.FormDefMapper;
import com.cmpp.business.search.engine.SearchEngine;
import com.cmpp.business.search.engine.SearchPage;
import com.cmpp.business.search.engine.SearchQuery;
import com.cmpp.business.search.entity.SearchDocument;
import com.cmpp.business.search.entity.SearchIndex;
import com.cmpp.business.search.mapper.SearchDocumentMapper;
import com.cmpp.business.search.mapper.SearchIndexMapper;
import com.cmpp.business.search.service.SearchIndexService;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 搜索索引服务实现(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 忠实旧系统"节点 × 表单 = 一个 Solr core"的索引组织方式(core_name 保持 nodeId_x_from_y),
 * 本地引擎用 search_document 承载; 重建时从 form_data(status=1) / content(status=2 已发布)抽取,
 * 对齐旧 SearchHelper.putData 与 InitSearchService 的索引初始化语义。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchIndexServiceImpl implements SearchIndexService {

    private final SearchIndexMapper indexMapper;
    private final SearchDocumentMapper documentMapper;
    private final FormDefMapper formDefMapper;
    private final FormDataMapper formDataMapper;
    private final ContentMapper contentMapper;
    private final DataScopeHelper dataScopeHelper;
    /** Spring 注入所有搜索引擎实现(LOCAL, 未来 SOLR) */
    private final List<SearchEngine> engines;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 表单数据中常见标题字段(重建索引时取主标题) */
    private static final String[] TITLE_KEYS = {
            "title", "name", "subject", "bt", "biaoti", "标题", "姓名", "名称"
    };

    // ============================ 设计时 CRUD ============================

    @Override
    public PageResult<SearchIndex> pageIndexes(long pageNum, long pageSize, String keyword, Long nodeId, String bizType) {
        Page<SearchIndex> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SearchIndex> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(SearchIndex::getIndexName, keyword)
                    .or().like(SearchIndex::getCoreName, keyword));
        }
        if (nodeId != null) {
            qw.eq(SearchIndex::getNodeId, nodeId);
        }
        if (bizType != null && !bizType.isBlank()) {
            qw.eq(SearchIndex::getBizType, bizType);
        }
        qw.orderByDesc(SearchIndex::getId);
        indexMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    @Override
    public SearchIndex getIndex(Long id) {
        SearchIndex idx = indexMapper.selectById(id);
        if (idx == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "搜索索引不存在: " + id);
        }
        return idx;
    }

    @Override
    public SearchIndex createIndex(SearchIndex idx) {
        if (idx.getNodeId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请选择所属节点");
        }
        String bizType = normalizeBizType(idx.getBizType());
        idx.setBizType(bizType);

        FormDef form = null;
        if ("FORM".equals(bizType)) {
            if (idx.getFormId() == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "表单索引必须选择表单定义");
            }
            form = formDefMapper.selectById(idx.getFormId());
            if (form == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "表单定义不存在: " + idx.getFormId());
            }
            // 表单归属节点为权威, 前端未显式传节点时回填
            if (idx.getNodeId() == null && form.getNodeId() != null) {
                idx.setNodeId(form.getNodeId());
            }
        }

        // core_name 忠实旧规范: nodeId_{nodeId}_from_{formId|content}
        String coreName = (idx.getCoreName() == null || idx.getCoreName().isBlank())
                ? buildCoreName(idx.getNodeId(), bizType, idx.getFormId())
                : idx.getCoreName().trim();
        Long dup = indexMapper.selectCount(new LambdaQueryWrapper<SearchIndex>()
                .eq(SearchIndex::getCoreName, coreName));
        if (dup != null && dup > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "索引库名已存在: " + coreName);
        }
        idx.setCoreName(coreName);

        if (idx.getIndexName() == null || idx.getIndexName().isBlank()) {
            idx.setIndexName("FORM".equals(bizType) && form != null ? form.getFormName() : "内容索引-" + idx.getNodeId());
        }
        if (idx.getEngine() == null || idx.getEngine().isBlank()) {
            idx.setEngine("LOCAL");
        }
        if (!"LOCAL".equals(idx.getEngine()) && !"SOLR".equals(idx.getEngine())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "不支持的搜索引擎: " + idx.getEngine());
        }
        // 表单索引未显式给 schema 时, 从设计器 configJson 提取可索引字段
        if (("FORM".equals(bizType)) && (idx.getSchemaJson() == null || idx.getSchemaJson().isBlank()) && form != null) {
            idx.setSchemaJson(extractSchema(form.getConfigJson()));
        }
        idx.setStatus(0);
        idx.setDocCount(0L);
        indexMapper.insert(idx);
        log.info("[搜索索引] 新建索引 id={} core={} biz={} node={}", idx.getId(), coreName, bizType, idx.getNodeId());
        return idx;
    }

    @Override
    public SearchIndex updateIndex(SearchIndex idx) {
        SearchIndex exist = getIndex(idx.getId());
        // 归属与 core 不允许变更(避免索引错位), 仅更新可编辑字段
        exist.setIndexName(idx.getIndexName());
        exist.setSchemaJson(idx.getSchemaJson());
        exist.setSearchHost(idx.getSearchHost());
        exist.setRemark(idx.getRemark());
        if (idx.getStatus() != null) {
            exist.setStatus(idx.getStatus());
        }
        if (idx.getEngine() != null && !idx.getEngine().isBlank()) {
            if (!"LOCAL".equals(idx.getEngine()) && !"SOLR".equals(idx.getEngine())) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "不支持的搜索引擎: " + idx.getEngine());
            }
            exist.setEngine(idx.getEngine());
        }
        indexMapper.updateById(exist);
        return exist;
    }

    @Override
    public void deleteIndex(Long id) {
        SearchIndex idx = getIndex(id);
        documentMapper.delete(new LambdaQueryWrapper<SearchDocument>().eq(SearchDocument::getIndexId, id));
        indexMapper.deleteById(id);
        log.info("[搜索索引] 删除索引 id={} core={} 及其文档", id, idx.getCoreName());
    }

    // ============================ 重建 / 测试 / 运行时 ============================

    @Override
    public Map<String, Object> rebuildIndex(Long id) {
        SearchIndex idx = getIndex(id);
        long start = System.currentTimeMillis();
        idx.setStatus(2);
        indexMapper.updateById(idx);
        try {
            // 先清空旧文档(逻辑删除), 再按业务数据全量重建
            documentMapper.delete(new LambdaQueryWrapper<SearchDocument>().eq(SearchDocument::getIndexId, id));

            List<SearchDocument> docs = new ArrayList<>();
            if ("CONTENT".equalsIgnoreCase(idx.getBizType())) {
                List<Content> contents = contentMapper.selectList(new LambdaQueryWrapper<Content>()
                        .eq(Content::getNodeId, idx.getNodeId())
                        .eq(Content::getStatus, 2)
                        .orderByDesc(Content::getId));
                for (Content c : contents) {
                    docs.add(buildContentDoc(c, idx));
                }
            } else {
                // FORM 域以 form_id 为权威归属(规避历史 node_id 雪花/0/19001 混用口径)
                List<FormData> dataList = formDataMapper.selectList(new LambdaQueryWrapper<FormData>()
                        .eq(FormData::getFormId, idx.getFormId())
                        .eq(FormData::getStatus, 1)
                        .orderByDesc(FormData::getId));
                for (FormData d : dataList) {
                    docs.add(buildFormDoc(d, idx));
                }
            }
            SearchEngine engine = pickEngine(idx.getEngine());
            for (SearchDocument doc : docs) {
                engine.upsert(idx, doc);
            }
            idx.setDocCount((long) docs.size());
            idx.setLastSyncTime(LocalDateTime.now());
            idx.setStatus(0);
            indexMapper.updateById(idx);

            long cost = System.currentTimeMillis() - start;
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("docCount", docs.size());
            result.put("costMs", cost);
            result.put("coreName", idx.getCoreName());
            log.info("[搜索索引] 重建完成 core={} docs={} cost={}ms", idx.getCoreName(), docs.size(), cost);
            return result;
        } catch (Exception e) {
            idx.setStatus(0);
            indexMapper.updateById(idx);
            log.error("[搜索索引] 重建失败 id={}: {}", id, e.getMessage(), e);
            throw new BusinessException(ResultCode.ERROR, "索引重建失败: " + e.getMessage());
        }
    }

    @Override
    public SearchPage testSearch(Long id, SearchQuery query) {
        SearchIndex idx = getIndex(id);
        dataScopeHelper.checkNodeAccessible(idx.getNodeId());
        query.setIndexId(id);
        return pickEngine(idx.getEngine()).search(query);
    }

    @Override
    public SearchPage runtimeSearch(SearchQuery query) {
        // 安全底线: 显式 nodeId 先过节点授权(普通用户越权直接 10003)
        dataScopeHelper.checkNodeAccessible(query.getNodeId());

        SearchIndex idx;
        if (query.getIndexId() != null) {
            idx = indexMapper.selectById(query.getIndexId());
        } else {
            LambdaQueryWrapper<SearchIndex> w = new LambdaQueryWrapper<SearchIndex>()
                    .eq(SearchIndex::getStatus, 0);
            if (query.getNodeId() != null) {
                w.eq(SearchIndex::getNodeId, query.getNodeId());
            }
            if ("CONTENT".equalsIgnoreCase(query.getBizType())) {
                w.eq(SearchIndex::getBizType, "CONTENT");
            } else if ("FORM".equalsIgnoreCase(query.getBizType())) {
                w.eq(SearchIndex::getBizType, "FORM");
                if (query.getFormId() != null) {
                    w.eq(SearchIndex::getFormId, query.getFormId());
                }
            }
            // bizType 为空(全部业务域): 不限制 biz_type, 取该节点下任意可用索引;
            // 命中后下方仍会对索引归属节点做一次授权校验, 普通用户越权返回 10003。
            w.last("limit 1");
            idx = indexMapper.selectOne(w);
        }
        if (idx == null) {
            // 未建索引时返回空页(前端提示先在设计时建索引/重建), 不报错打断运行时
            return SearchPage.empty(query.getPageNum(), query.getPageSize());
        }
        dataScopeHelper.checkNodeAccessible(idx.getNodeId());
        query.setIndexId(idx.getId());
        return pickEngine(idx.getEngine()).search(query);
    }

    // ============================ 表单钩子增量同步 ============================

    @Override
    public void onFormSubmitted(FormDef form, FormData data) {
        if (form == null || data == null || data.getId() == null) {
            return;
        }
        SearchIndex idx = findFormIndex(form.getId());
        if (idx == null) {
            return;
        }
        try {
            SearchDocument doc = buildFormDoc(data, idx);
            pickEngine(idx.getEngine()).upsert(idx, doc);
            idx.setDocCount(documentMapper.selectCount(new LambdaQueryWrapper<SearchDocument>()
                    .eq(SearchDocument::getIndexId, idx.getId())));
            idx.setLastSyncTime(LocalDateTime.now());
            indexMapper.updateById(idx);
        } catch (Exception e) {
            // 索引同步失败不影响表单提交主流程(与旧系统推 Solr 失败仅记录日志一致)
            log.warn("[搜索索引] 表单提交增量入索引失败 formId={} dataId={}: {}", form.getId(), data.getId(), e.getMessage());
        }
    }

    @Override
    public void onFormDeleted(FormDef form, FormData data) {
        if (form == null || data == null || data.getId() == null) {
            return;
        }
        SearchIndex idx = findFormIndex(form.getId());
        if (idx == null) {
            return;
        }
        try {
            pickEngine(idx.getEngine()).deleteByBiz(idx, Collections.singletonList(data.getId()));
        } catch (Exception e) {
            log.warn("[搜索索引] 表单删除移除索引失败 formId={} dataId={}: {}", form.getId(), data.getId(), e.getMessage());
        }
    }

    private SearchIndex findFormIndex(Long formId) {
        return indexMapper.selectOne(new LambdaQueryWrapper<SearchIndex>()
                .eq(SearchIndex::getBizType, "FORM")
                .eq(SearchIndex::getFormId, formId)
                .eq(SearchIndex::getStatus, 0)
                .last("limit 1"));
    }

    // ============================ 文档抽取 / 工具 ============================

    /** 从表单数据构建索引文档: 标题取常见标题字段, 全文优先 search_text, 否则拼接 data_json 值 */
    private SearchDocument buildFormDoc(FormData d, SearchIndex idx) {
        SearchDocument doc = new SearchDocument();
        doc.setIndexId(idx.getId());
        doc.setNodeId(idx.getNodeId());
        doc.setBizType("FORM");
        doc.setBizId(d.getId());
        doc.setFieldsJson(d.getDataJson());

        Map<String, Object> dataMap = parseJsonMap(d.getDataJson());
        doc.setTitle(extractTitle(dataMap, d.getBizKey(), d.getId()));

        String fullText = d.getSearchText();
        if (fullText == null || fullText.isBlank()) {
            StringBuilder sb = new StringBuilder();
            for (Object v : dataMap.values()) {
                if (v != null) {
                    sb.append(String.valueOf(v)).append(' ');
                }
            }
            fullText = sb.toString();
        }
        doc.setContentText(fullText);
        return doc;
    }

    /** 从已发布内容构建索引文档 */
    private SearchDocument buildContentDoc(Content c, SearchIndex idx) {
        SearchDocument doc = new SearchDocument();
        doc.setIndexId(idx.getId());
        doc.setNodeId(idx.getNodeId());
        doc.setBizType("CONTENT");
        doc.setBizId(c.getId());
        doc.setTitle(c.getTitle());
        String plainHtml = c.getContentHtml() == null ? "" : c.getContentHtml().replaceAll("<[^>]+>", " ");
        String fullText = String.join(" ",
                nz(c.getTitle()), nz(c.getSubtitle()), nz(c.getSummary()),
                plainHtml, nz(c.getAuthor()), nz(c.getSource()));
        doc.setContentText(fullText.replaceAll("\\s+", " ").trim());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("author", c.getAuthor());
        fields.put("source", c.getSource());
        fields.put("categoryId", c.getCategoryId());
        fields.put("status", c.getStatus());
        fields.put("publishTime", c.getPublishTime() == null ? null : c.getPublishTime().toString());
        doc.setFieldsJson(toJson(fields));
        return doc;
    }

    private String extractTitle(Map<String, Object> dataMap, String bizKey, Long id) {
        for (String key : TITLE_KEYS) {
            Object v = dataMap.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return String.valueOf(v);
            }
        }
        return bizKey != null && !bizKey.isBlank() ? bizKey : "表单数据#" + id;
    }

    /**
     * 从表单设计器 configJson 提取可索引字段 schema(对齐旧 schemaConfig)。
     * 容错: 设计器 JSON 结构可能为 {fields:[...]} 或 {form:{fields:[...]}}, 找不到返回空数组。
     */
    private String extractSchema(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return "[]";
        }
        try {
            JsonNode root = JSON.readTree(configJson);
            JsonNode fields = root.get("fields");
            if (fields == null && root.has("form")) {
                fields = root.get("form").get("fields");
            }
            if (fields == null || !fields.isArray()) {
                return "[]";
            }
            List<Map<String, Object>> schema = new ArrayList<>();
            for (JsonNode f : fields) {
                String name = firstText(f, "field", "name", "key", "prop");
                if (name == null || name.isBlank()) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("f_name", name);
                item.put("f_type", firstText(f, "type", "dataType") == null ? "VARCHAR" : firstText(f, "type", "dataType"));
                item.put("f_allowNull", true);
                item.put("l_allowSearch", true);
                item.put("l_allowSort", false);
                item.put("indexType", 3);
                schema.add(item);
            }
            return JSON.writeValueAsString(schema);
        } catch (Exception e) {
            log.warn("[搜索索引] 解析表单 schema 失败, 按空 schema 处理: {}", e.getMessage());
            return "[]";
        }
    }

    private SearchEngine pickEngine(String code) {
        String target = code == null ? "LOCAL" : code.toUpperCase();
        for (SearchEngine e : engines) {
            if (target.equalsIgnoreCase(e.engineCode())) {
                return e;
            }
        }
        // 兜底本地引擎
        return engines.stream().filter(e -> "LOCAL".equalsIgnoreCase(e.engineCode())).findFirst()
                .orElseThrow(() -> new BusinessException(ResultCode.ERROR, "无可用搜索引擎: " + target));
    }

    private String normalizeBizType(String bizType) {
        if (bizType == null || bizType.isBlank()) {
            return "FORM";
        }
        String b = bizType.trim().toUpperCase();
        if (!"FORM".equals(b) && !"CONTENT".equals(b)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "业务域仅支持 FORM/CONTENT: " + bizType);
        }
        return b;
    }

    private String buildCoreName(Long nodeId, String bizType, Long formId) {
        if ("CONTENT".equals(bizType)) {
            return "nodeId_" + nodeId + "_from_content";
        }
        return "nodeId_" + nodeId + "_from_" + formId;
    }

    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return JSON.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private String toJson(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String firstText(JsonNode node, String... keys) {
        for (String k : keys) {
            JsonNode v = node.get(k);
            if (v != null && !v.isNull()) {
                String s = v.asText();
                if (s != null && !s.isBlank()) {
                    return s;
                }
            }
        }
        return null;
    }

    private String nz(String s) {
        return s == null ? "" : s;
    }
}
