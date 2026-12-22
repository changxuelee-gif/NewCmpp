package com.cmpp.business.search.engine;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.search.entity.SearchDocument;
import com.cmpp.business.search.entity.SearchIndex;
import com.cmpp.business.search.mapper.SearchDocumentMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * MySQL 本地搜索引擎(阶段 9b-5a, 默认)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 用 search_document 文档表的 title/content_text 做参数化 LIKE 检索, 忠实旧简单搜索语义:
 * <ul>
 *   <li>空格分隔多个词 = AND(每个词在标题或正文中命中);</li>
 *   <li>{@code #} 分隔 = OR(如 name:zhang#li);</li>
 *   <li>词前 {@code -} = NOT(如 -name:张三);</li>
 *   <li>排序字段白名单, 默认 id desc; 分页上限 1000(对齐旧 resetLimit)。</li>
 * </ul>
 * 本引擎不做中文分词与相关度打分(本地兜底), 生产高精度检索在阶段10 由 SolrCloud 引擎承接。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalSearchEngine implements SearchEngine {

    private final SearchDocumentMapper documentMapper;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 排序字段白名单(列名 -> 实体属性), 防止 ORDER BY 注入 */
    private static final Map<String, String> SORT_WHITELIST = Map.of(
            "id", "id",
            "title", "title",
            "createtime", "createTime",
            "create_time", "createTime"
    );

    @Override
    public String engineCode() {
        return "LOCAL";
    }

    @Override
    public SearchPage search(SearchQuery q) {
        if (q.getIndexId() == null) {
            return SearchPage.empty(q.getPageNum(), q.getPageSize());
        }
        long size = Math.min(Math.max(q.getPageSize(), 1), 1000);
        long current = Math.max(q.getPageNum(), 1);

        LambdaQueryWrapper<SearchDocument> qw = new LambdaQueryWrapper<>();
        qw.eq(SearchDocument::getIndexId, q.getIndexId());
        appendKeyword(qw, q.getKeyword());
        // 排序: 白名单 + 方向, 默认 id desc
        String col = SORT_WHITELIST.get(q.getSortField() == null ? "" : q.getSortField().trim().toLowerCase());
        boolean asc = "asc".equalsIgnoreCase(q.getSortOrder());
        if (col == null) {
            qw.orderByDesc(SearchDocument::getId);
        } else if ("title".equals(col)) {
            qw.orderBy(true, asc, SearchDocument::getTitle);
        } else if ("createTime".equals(col)) {
            qw.orderBy(true, asc, SearchDocument::getCreateTime);
        } else {
            qw.orderBy(true, asc, SearchDocument::getId);
        }

        Page<SearchDocument> page = new Page<>(current, size);
        documentMapper.selectPage(page, qw);

        List<SearchHit> hits = new ArrayList<>();
        for (SearchDocument d : page.getRecords()) {
            hits.add(toHit(d, q.getFields()));
        }
        return new SearchPage(hits, page.getTotal(), current, size);
    }

    /**
     * 追加关键词条件: # 分组 OR, 组内空格 AND, 前缀 - 为 NOT。
     * 全部使用 MyBatis-Plus 参数化 like/notLike, 无 SQL 注入面。
     */
    private void appendKeyword(LambdaQueryWrapper<SearchDocument> qw, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return;
        }
        String[] orGroups = keyword.split("#");
        qw.and(outer -> {
            for (int gi = 0; gi < orGroups.length; gi++) {
                String group = orGroups[gi].trim();
                if (group.isEmpty()) {
                    continue;
                }
                String[] andWords = group.split("\\s+");
                outer.or(grp -> {
                    for (String raw : andWords) {
                        String w = raw.trim();
                        if (w.isEmpty()) {
                            continue;
                        }
                        boolean not = w.startsWith("-");
                        String term = not ? w.substring(1) : w;
                        if (term.isEmpty()) {
                            continue;
                        }
                        if (not) {
                            // NOT: 标题与正文都不含该词
                            grp.notLike(SearchDocument::getTitle, term)
                                    .notLike(SearchDocument::getContentText, term);
                        } else {
                            // AND 词: 标题或正文命中
                            grp.and(wrapper -> wrapper.like(SearchDocument::getTitle, term)
                                    .or().like(SearchDocument::getContentText, term));
                        }
                    }
                });
            }
        });
    }

    /** 文档实体转命中结果, 并按 fields 白名单裁剪字段快照 */
    private SearchHit toHit(SearchDocument d, List<String> fields) {
        Map<String, Object> fieldMap = parseFields(d.getFieldsJson());
        if (fields != null && !fields.isEmpty()) {
            Map<String, Object> filtered = new java.util.HashMap<>();
            for (String f : fields) {
                if (fieldMap.containsKey(f)) {
                    filtered.put(f, fieldMap.get(f));
                }
            }
            fieldMap = filtered;
        }
        String summary = d.getContentText();
        if (summary != null && summary.length() > 300) {
            summary = summary.substring(0, 300);
        }
        return new SearchHit(d.getBizId(), d.getTitle(), summary, fieldMap);
    }

    private Map<String, Object> parseFields(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return JSON.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    @Override
    public void upsert(SearchIndex index, SearchDocument doc) {
        SearchDocument exist = documentMapper.selectOne(new LambdaQueryWrapper<SearchDocument>()
                .eq(SearchDocument::getIndexId, index.getId())
                .eq(SearchDocument::getBizId, doc.getBizId())
                .last("limit 1"));
        if (exist == null) {
            doc.setIndexId(index.getId());
            doc.setNodeId(index.getNodeId());
            doc.setBizType(index.getBizType());
            documentMapper.insert(doc);
        } else {
            exist.setTitle(doc.getTitle());
            exist.setContentText(doc.getContentText());
            exist.setFieldsJson(doc.getFieldsJson());
            exist.setNodeId(index.getNodeId());
            exist.setBizType(index.getBizType());
            documentMapper.updateById(exist);
        }
    }

    @Override
    public void deleteByBiz(SearchIndex index, Collection<Long> bizIds) {
        if (bizIds == null || bizIds.isEmpty()) {
            return;
        }
        documentMapper.delete(new LambdaQueryWrapper<SearchDocument>()
                .eq(SearchDocument::getIndexId, index.getId())
                .in(SearchDocument::getBizId, bizIds));
    }

    @Override
    public boolean ping() {
        // 本地引擎依赖 MySQL, 能拿到 Mapper 即视为可用
        return true;
    }
}
