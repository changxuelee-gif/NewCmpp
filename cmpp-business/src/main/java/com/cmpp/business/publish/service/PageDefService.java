package com.cmpp.business.publish.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.publish.engine.PublishCacheManager;
import com.cmpp.business.publish.entity.PageAccessLog;
import com.cmpp.business.publish.entity.PageDef;
import com.cmpp.business.publish.mapper.PageAccessLogMapper;
import com.cmpp.business.publish.mapper.PageDefMapper;
import com.cmpp.common.result.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 动态发布页面定义服务(阶段8)。
 * <p>开发者: licx 2026-12。负责 page_def 的 CRUD、发布/下线、缓存失效、访问日志与统计、
 * 旧 cmpp_dynamicpage/cmpp_dynamic2page 批量迁移幂等导入。</p>
 *
 * @author licx
 */
@Service
public class PageDefService {

    private final PageDefMapper pageMapper;
    private final PageAccessLogMapper accessLogMapper;
    private final PublishCacheManager cacheManager;

    public PageDefService(PageDefMapper pageMapper, PageAccessLogMapper accessLogMapper, PublishCacheManager cacheManager) {
        this.pageMapper = pageMapper;
        this.accessLogMapper = accessLogMapper;
        this.cacheManager = cacheManager;
    }

    /** 分页查询页面 */
    public PageResult<PageDef> page(long pageNum, long pageSize, String keyword, Integer status, String source, Long nodeId) {
        Page<PageDef> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<PageDef> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            qw.and(w -> w.like(PageDef::getPageName, keyword)
                    .or().like(PageDef::getPageCode, keyword)
                    .or().like(PageDef::getPageUrl, keyword));
        }
        if (status != null) {
            qw.eq(PageDef::getStatus, status);
        }
        if (StringUtils.hasText(source)) {
            qw.eq(PageDef::getSource, source);
        }
        if (nodeId != null) {
            qw.eq(PageDef::getNodeId, nodeId);
        }
        qw.orderByDesc(PageDef::getId);
        pageMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    public PageDef detail(Long id) {
        return pageMapper.selectById(id);
    }

    /** 新增页面(后台手动) */
    public Long create(PageDef dto) {
        validate(dto);
        if (!StringUtils.hasText(dto.getPageCode())) {
            dto.setPageCode("p" + System.currentTimeMillis());
        }
        if (dto.getStatus() == null) {
            dto.setStatus(0);
        }
        if (!StringUtils.hasText(dto.getSource())) {
            dto.setSource("manual");
        }
        dto.setVersion(1);
        pageMapper.insert(dto);
        return dto.getId();
    }

    /** 更新页面(后台手动), 版本号 +1 */
    public void update(PageDef dto) {
        validate(dto);
        PageDef exist = pageMapper.selectById(dto.getId());
        if (exist == null) {
            throw new IllegalArgumentException("页面不存在: " + dto.getId());
        }
        dto.setVersion((exist.getVersion() == null ? 1 : exist.getVersion()) + 1);
        pageMapper.updateById(dto);
        // 定义变更后失效该页缓存, 避免旧 HTML 残留
        cacheManager.evictByPage(dto.getId());
    }

    /** 逻辑删除页面并清缓存 */
    public void remove(Long id) {
        pageMapper.deleteById(id);
        cacheManager.evictByPage(id);
    }

    /** 发布: status=1 + 发布时间, 并清旧缓存 */
    public void publish(Long id) {
        PageDef p = pageMapper.selectById(id);
        if (p == null) {
            throw new IllegalArgumentException("页面不存在: " + id);
        }
        p.setStatus(1);
        p.setPublishTime(LocalDateTime.now());
        pageMapper.updateById(p);
        cacheManager.evictByPage(id);
    }

    /** 下线: status=2 并清缓存 */
    public void offline(Long id) {
        PageDef p = pageMapper.selectById(id);
        if (p == null) {
            throw new IllegalArgumentException("页面不存在: " + id);
        }
        p.setStatus(2);
        pageMapper.updateById(p);
        cacheManager.evictByPage(id);
    }

    /** 失效单页缓存 */
    public int evict(Long id) {
        return cacheManager.evictByPage(id);
    }

    /** 清空全部缓存 */
    public int evictAll() {
        return cacheManager.evictAll();
    }

    public List<Map<String, Object>> cacheSnapshot() {
        return cacheManager.snapshot();
    }

    /** 访问日志分页 */
    public PageResult<PageAccessLog> accessLogPage(long pageNum, long pageSize, Long pageId, String pageCode) {
        Page<PageAccessLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<PageAccessLog> qw = new LambdaQueryWrapper<>();
        if (pageId != null) {
            qw.eq(PageAccessLog::getPageId, pageId);
        }
        if (StringUtils.hasText(pageCode)) {
            qw.like(PageAccessLog::getPageCode, pageCode);
        }
        qw.orderByDesc(PageAccessLog::getAccessTime);
        accessLogMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    /** 访问统计: 总 PV/今日 PV/平均耗时/缓存命中率/近 7 天趋势 */
    public Map<String, Object> accessStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalPv", accessLogMapper.selectCount(null));
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        stats.put("todayPv", accessLogMapper.selectCount(new LambdaQueryWrapper<PageAccessLog>()
                .ge(PageAccessLog::getAccessTime, todayStart)));

        List<Map<String, Object>> agg = accessLogMapper.selectMaps(new QueryWrapper<PageAccessLog>()
                .select("COALESCE(AVG(cost_ms),0) AS avgCost",
                        "COALESCE(SUM(cache_hit),0) AS cacheHits",
                        "COUNT(*) AS pv"));
        if (!agg.isEmpty()) {
            Map<String, Object> a = agg.get(0);
            stats.put("avgCostMs", Math.round(((Number) a.getOrDefault("avgCost", 0)).doubleValue() * 100) / 100.0);
            long pv = ((Number) a.getOrDefault("pv", 0)).longValue();
            long hits = ((Number) a.getOrDefault("cacheHits", 0)).longValue();
            stats.put("cacheHitRate", pv == 0 ? 0 : Math.round(hits * 1000.0 / pv) / 10.0);
        } else {
            stats.put("avgCostMs", 0);
            stats.put("cacheHitRate", 0);
        }

        // 近 7 天每日 PV/平均耗时
        LocalDateTime since = LocalDate.now().minusDays(6).atStartOfDay();
        List<Map<String, Object>> daily = accessLogMapper.selectMaps(new QueryWrapper<PageAccessLog>()
                .select("DATE(access_time) AS d", "COUNT(*) AS pv", "COALESCE(AVG(cost_ms),0) AS avgCost")
                .ge("access_time", since)
                .groupBy("DATE(access_time)")
                .orderByAsc("d"));
        stats.put("daily", daily);
        return stats;
    }

    /**
     * 旧动态页面批量迁移幂等导入。
     * 入参 items 字段: source(legacy_v1/legacy_v2)、legacyId、nodeId、pageName、pageUrl、description、
     * paramsJson、domain、dataExpression、cacheSeconds、status、statisticsUrl。
     * 幂等键: source + legacy_id; 存在则更新, 不存在则新增。
     */
    public Map<String, Object> importLegacy(List<Map<String, Object>> items) {
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> it : items) {
                try {
                    String source = str(it, "source");
                    String legacyId = str(it, "legacyId");
                    if (!StringUtils.hasText(source) || !StringUtils.hasText(legacyId)) {
                        failed++;
                        errors.add("缺少 source/legacyId: " + it);
                        continue;
                    }
                    PageDef exist = pageMapper.selectOne(new LambdaQueryWrapper<PageDef>()
                            .eq(PageDef::getSource, source)
                            .eq(PageDef::getLegacyId, legacyId)
                            .last("limit 1"));
                    PageDef p = exist != null ? exist : new PageDef();
                    p.setSource(source);
                    p.setLegacyId(legacyId);
                    p.setNodeId(longVal(it, "nodeId"));
                    p.setPageName(str(it, "pageName"));
                    p.setPageUrl(str(it, "pageUrl"));
                    p.setDescription(str(it, "description"));
                    p.setParamsJson(str(it, "paramsJson"));
                    p.setDomain(str(it, "domain"));
                    p.setDataExpression(str(it, "dataExpression"));
                    p.setStatisticsUrl(str(it, "statisticsUrl"));
                    Integer cache = intVal(it, "cacheSeconds");
                    p.setCacheSeconds(cache == null ? 0 : cache);
                    p.setStatus(mapLegacyStatus(source, intVal(it, "status")));
                    // 迁移页面编码唯一且可辨识: legacy_v1_4 / legacy_v2_61
                    p.setPageCode("legacy_" + source.replace("legacy_", "") + "_" + legacyId);
                    if (exist == null) {
                        p.setVersion(1);
                        if (p.getStatus() == 1) {
                            p.setPublishTime(LocalDateTime.now());
                        }
                        pageMapper.insert(p);
                        created++;
                    } else {
                        pageMapper.updateById(p);
                        updated++;
                    }
                } catch (Exception e) {
                    failed++;
                    errors.add(String.valueOf(it.get("legacyId")) + ": " + e.getMessage());
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", items == null ? 0 : items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors.size() > 20 ? errors.subList(0, 20) : errors);
        return result;
    }

    /** 旧 v2 status: 1 启用->1 已发布; -1 删除->2 下线; 其余->0 草稿。v1 无状态字段, 默认草稿 */
    private Integer mapLegacyStatus(String source, Integer oldStatus) {
        if ("legacy_v2".equals(source) && oldStatus != null) {
            if (oldStatus == 1) {
                return 1;
            }
            if (oldStatus == -1) {
                return 2;
            }
        }
        return 0;
    }

    private void validate(PageDef dto) {
        if (!StringUtils.hasText(dto.getPageName())) {
            throw new IllegalArgumentException("页面名称不能为空");
        }
        if (!StringUtils.hasText(dto.getPageCode())) {
            throw new IllegalArgumentException("页面编码不能为空");
        }
        Long dup = pageMapper.selectCount(new LambdaQueryWrapper<PageDef>()
                .eq(PageDef::getPageCode, dto.getPageCode())
                .ne(dto.getId() != null, PageDef::getId, dto.getId()));
        if (dup != null && dup > 0) {
            throw new IllegalArgumentException("页面编码已存在: " + dto.getPageCode());
        }
    }

    private String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : String.valueOf(v);
    }

    private Long longVal(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null || String.valueOf(v).isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer intVal(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null || String.valueOf(v).isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
