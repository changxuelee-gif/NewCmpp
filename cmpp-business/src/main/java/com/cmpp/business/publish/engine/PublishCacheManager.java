package com.cmpp.business.publish.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 页面渲染本地 TTL 缓存(阶段8)。
 * <p>开发者: licx 2026-12。单体阶段先用 Caffeine 等价的 ConcurrentHashMap + 过期时间实现,
 * 零额外依赖、可手动失效; 阶段10 拆独立发布服务时可平滑替换为 Redis 多级缓存(方案 4.5)。
 * key = pageId + ":" + 规范化查询串; 缓存条目记录命中次数与剩余 TTL, 供发布监控页展示。</p>
 *
 * @author licx
 */
@Component
public class PublishCacheManager {

    private static final Logger log = LoggerFactory.getLogger(PublishCacheManager.class);

    /** 缓存条目 */
    private static final class Entry {
        final String html;
        final long expireAt;
        final long createdAt;
        final long pageId;
        final String pageCode;
        volatile int hits;

        Entry(String html, long expireAt, long pageId, String pageCode) {
            this.html = html;
            this.expireAt = expireAt;
            this.createdAt = System.currentTimeMillis();
            this.pageId = pageId;
            this.pageCode = pageCode;
        }
    }

    private final Map<String, Entry> cache = new ConcurrentHashMap<>();

    /** 读取缓存, 过期/不存在返回 null(过期条目顺手清除) */
    public String get(String key) {
        Entry e = cache.get(key);
        if (e == null) {
            return null;
        }
        if (System.currentTimeMillis() > e.expireAt) {
            cache.remove(key, e);
            return null;
        }
        e.hits++;
        return e.html;
    }

    /** 写入缓存, ttlSeconds<=0 时不缓存 */
    public void put(String key, String html, int ttlSeconds, long pageId, String pageCode) {
        if (ttlSeconds <= 0 || html == null) {
            return;
        }
        cache.put(key, new Entry(html, System.currentTimeMillis() + ttlSeconds * 1000L, pageId, pageCode));
    }

    /** 按页面 ID 失效该页全部查询串缓存 */
    public int evictByPage(Long pageId) {
        String prefix = pageId + ":";
        int[] removed = {0};
        cache.keySet().removeIf(k -> {
            if (k.startsWith(prefix)) {
                removed[0]++;
                return true;
            }
            return false;
        });
        if (removed[0] > 0) {
            log.info("[阶段8] 页面 {} 缓存失效 {} 条", pageId, removed[0]);
        }
        return removed[0];
    }

    /** 清空全部页面缓存 */
    public int evictAll() {
        int n = cache.size();
        cache.clear();
        log.info("[阶段8] 清空全部页面缓存 {} 条", n);
        return n;
    }

    public int size() {
        return cache.size();
    }

    /** 监控快照: 每条缓存的页面/剩余秒数/命中次数/字节大小 */
    public List<Map<String, Object>> snapshot() {
        List<Map<String, Object>> list = new ArrayList<>();
        long now = System.currentTimeMillis();
        cache.forEach((key, e) -> {
            long remainMs = e.expireAt - now;
            if (remainMs <= 0) {
                return;
            }
            list.add(Map.of(
                    "cacheKey", key,
                    "pageId", e.pageId,
                    "pageCode", e.pageCode == null ? "" : e.pageCode,
                    "ttlRemainingSeconds", remainMs / 1000,
                    "hits", e.hits,
                    "bytes", e.html.length()
            ));
        });
        return list;
    }
}
