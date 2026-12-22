package com.cmpp.business.subscription.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.subscription.entity.SubPushLog;
import com.cmpp.business.subscription.entity.SubSource;
import com.cmpp.business.subscription.entity.SubSubscription;
import com.cmpp.business.subscription.mapper.SubPushLogMapper;
import com.cmpp.business.subscription.mapper.SubSourceMapper;
import com.cmpp.business.subscription.mapper.SubSubscriptionMapper;
import com.cmpp.business.subscription.service.SubSubscriptionService;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * 订阅服务实现(阶段 9b-4)。
 * <p>对齐旧 SourceAction: subscribeList/subscribe/updateSubscribe/updateSubscribeStatus/
 * deleteSubscribe/viewSubscribe; 运行时推送与回放见 {@link SubPushService}。</p>
 *
 * @author licx 2026-12 全新重构
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubSubscriptionServiceImpl implements SubSubscriptionService {

    private final SubSubscriptionMapper subscriptionMapper;
    private final SubSourceMapper sourceMapper;
    private final SubPushLogMapper pushLogMapper;
    private final ObjectMapper objectMapper;

    @Override
    public PageResult<SubSubscription> page(long pageNum, long pageSize, String keyword, Long sourceId, Integer status) {
        LambdaQueryWrapper<SubSubscription> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            w.like(SubSubscription::getName, keyword);
        }
        if (sourceId != null) {
            w.eq(SubSubscription::getSourceId, sourceId);
        }
        if (status != null) {
            w.eq(SubSubscription::getStatus, status);
        }
        w.orderByDesc(SubSubscription::getId);
        return PageResult.of(subscriptionMapper.selectPage(new Page<>(pageNum, pageSize), w));
    }

    @Override
    public List<Map<String, Object>> listBySource(Long sourceId) {
        List<SubSubscription> subs = subscriptionMapper.selectList(new LambdaQueryWrapper<SubSubscription>()
                .eq(SubSubscription::getSourceId, sourceId)
                .orderByDesc(SubSubscription::getId));
        // 推送审计聚合(替代旧 OSCache 的 SourceSubscribeInfo 内存计数)
        Map<Long, Map<String, Object>> statMap = new HashMap<>();
        List<Map<String, Object>> agg = pushLogMapper.selectMaps(new QueryWrapper<SubPushLog>()
                .select("subscription_id",
                        "count(*) as total",
                        "sum(case when status = 'SUCCESS' then 1 else 0 end) as success",
                        "sum(case when status <> 'SUCCESS' then 1 else 0 end) as fail",
                        "max(create_time) as last_push",
                        "max(case when status <> 'SUCCESS' then error_message end) as last_error")
                .eq("source_id", sourceId)
                .groupBy("subscription_id"));
        for (Map<String, Object> row : agg) {
            Object sid = row.get("subscription_id");
            if (sid != null) {
                statMap.put(Long.valueOf(sid.toString()), row);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (SubSubscription sub : subs) {
            Map<String, Object> item = objectMapper.convertValue(sub, Map.class);
            Map<String, Object> stat = statMap.get(sub.getId());
            item.put("totalCount", stat == null ? 0L : num(stat.get("total")));
            item.put("successCount", stat == null ? 0L : num(stat.get("success")));
            item.put("failCount", stat == null ? 0L : num(stat.get("fail")));
            item.put("lastPushTime", stat == null ? null : stat.get("last_push"));
            item.put("lastError", stat == null ? null : stat.get("last_error"));
            result.add(item);
        }
        return result;
    }

    @Override
    public SubSubscription detail(Long id) {
        SubSubscription sub = subscriptionMapper.selectById(id);
        if (sub == null) {
            throw new IllegalArgumentException("订阅不存在: " + id);
        }
        return sub;
    }

    @Override
    public SubSubscription create(SubSubscription body) {
        if (body.getSourceId() == null) {
            throw new IllegalArgumentException("所属数据源不能为空");
        }
        SubSource source = sourceMapper.selectById(body.getSourceId());
        if (source == null) {
            throw new IllegalArgumentException("所属数据源不存在: " + body.getSourceId());
        }
        if (!StringUtils.hasText(body.getName())) {
            throw new IllegalArgumentException("订阅名称不能为空");
        }
        body.setId(null);
        // 对齐旧 SourceAction.subscribe: 动态前端(dynIds)走 dyn:// 重写, 直接 NORMAL/post;
        // 普通回调初始 CHECKING(1) 等待审核
        if (StringUtils.hasText(body.getDynIds())) {
            body.setStatus(0);
            body.setMethod("post");
        } else if (body.getStatus() == null) {
            body.setStatus(1);
        }
        if (!StringUtils.hasText(body.getMethod())) {
            body.setMethod("post");
        }
        if (body.getRetryCount() == null || body.getRetryCount() <= 0) {
            body.setRetryCount(3);
        }
        if (body.getSubscribeDate() == null) {
            body.setSubscribeDate(LocalDateTime.now());
        }
        if (!StringUtils.hasText(body.getSource())) {
            body.setSource("manual");
        }
        body.setCreator(currentUser());
        subscriptionMapper.insert(body);
        return body;
    }

    @Override
    public void update(Long id, SubSubscription body) {
        SubSubscription exists = detail(id);
        if (StringUtils.hasText(body.getName())) {
            exists.setName(body.getName());
        }
        if (StringUtils.hasText(body.getCallBackUrl())) {
            exists.setCallBackUrl(body.getCallBackUrl());
        }
        if (StringUtils.hasText(body.getMethod())) {
            exists.setMethod(body.getMethod());
        }
        if (body.getFieldList() != null) {
            exists.setFieldList(body.getFieldList());
        }
        if (body.getScriptContent() != null) {
            exists.setScriptContent(body.getScriptContent());
        }
        if (body.getDynIds() != null) {
            exists.setDynIds(body.getDynIds());
        }
        if (body.getRetryCount() != null && body.getRetryCount() > 0) {
            exists.setRetryCount(body.getRetryCount());
        }
        if (body.getStatus() != null) {
            exists.setStatus(body.getStatus());
        }
        subscriptionMapper.updateById(exists);
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        if (status == null || status < 0 || status > 5) {
            throw new IllegalArgumentException("非法订阅状态: " + status);
        }
        detail(id);
        // 仅更新状态列, 避免覆盖其他字段
        subscriptionMapper.update(null, new LambdaUpdateWrapper<SubSubscription>()
                .eq(SubSubscription::getId, id)
                .set(SubSubscription::getStatus, status));
    }

    @Override
    public void delete(Long id) {
        detail(id);
        subscriptionMapper.deleteById(id);
    }

    @Override
    public Map<String, Object> importSubscriptions(List<Map<String, Object>> subscriptions, Map<Long, Long> sourceIdMap) {
        int created = 0, updated = 0, skipped = 0;
        if (subscriptions != null) {
            for (Map<String, Object> row : subscriptions) {
                Long oldId = toLong(row.get("oldId") != null ? row.get("oldId") : row.get("id"));
                Long oldSourceId = toLong(row.get("oldSourceId") != null ? row.get("oldSourceId") : row.get("sourceId"));
                Long newSourceId = oldSourceId == null ? null : sourceIdMap.get(oldSourceId);
                if (oldId == null || newSourceId == null) {
                    // 旧数据源缺失或未映射, 订阅无法挂接, 跳过并计数(迁移报告可追溯)
                    skipped++;
                    continue;
                }
                SubSubscription entity = subscriptionMapper.selectOne(new LambdaQueryWrapper<SubSubscription>()
                        .eq(SubSubscription::getOldId, oldId).last("LIMIT 1"));
                boolean isNew = entity == null;
                if (isNew) {
                    entity = new SubSubscription();
                    entity.setOldId(oldId);
                    entity.setSource("legacy");
                }
                entity.setSourceId(newSourceId);
                entity.setOldSourceId(oldSourceId.intValue());
                entity.setName(str(row.get("name")));
                entity.setCallBackUrl(str(row.get("callBackUrl") != null ? row.get("callBackUrl") : row.get("call_back_url")));
                entity.setMethod(str(row.get("method")));
                entity.setFieldList(str(row.get("fieldList") != null ? row.get("fieldList") : row.get("field_list")));
                entity.setCreator(str(row.get("creator")));
                entity.setStatus(toInt(row.get("status")) == null ? 1 : toInt(row.get("status")));
                entity.setSubscribeDate(secToDateTime(row.get("subscribeDate") != null ? row.get("subscribeDate") : row.get("subscribe_date")));
                entity.setLastPushDate(secToDateTime(row.get("lastPushDate") != null ? row.get("lastPushDate") : row.get("last_push_date")));
                if (isNew) {
                    subscriptionMapper.insert(entity);
                    created++;
                } else {
                    subscriptionMapper.updateById(entity);
                    updated++;
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("updated", updated);
        result.put("skipped", skipped);
        return result;
    }

    private String currentUser() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }

    private LocalDateTime secToDateTime(Object sec) {
        Long s = toLong(sec);
        if (s == null) {
            return null;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(s), ZoneId.systemDefault());
    }

    private static long num(Object o) {
        return o == null ? 0L : Long.parseLong(o.toString());
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static Long toLong(Object o) {
        if (o == null || o.toString().isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer toInt(Object o) {
        Long l = toLong(o);
        return l == null ? null : l.intValue();
    }
}
