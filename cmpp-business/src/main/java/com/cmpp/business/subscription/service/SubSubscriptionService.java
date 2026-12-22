package com.cmpp.business.subscription.service;

import com.cmpp.business.subscription.entity.SubSubscription;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 数据订阅-订阅服务(阶段 9b-4, 对齐旧 SourceAction 订阅段)。
 *
 * @author licx 2026-12 全新重构
 */
public interface SubSubscriptionService {

    /** 订阅分页(按数据源/状态/名称过滤) */
    PageResult<SubSubscription> page(long pageNum, long pageSize, String keyword, Long sourceId, Integer status);

    /** 某数据源下全部订阅, 附推送审计聚合统计(替代旧 OSCache info) */
    List<Map<String, Object>> listBySource(Long sourceId);

    /** 订阅详情(含脚本正文) */
    SubSubscription detail(Long id);

    /** 新建订阅(普通回调默认待审核 CHECKING; dynIds 动态前端默认正常 NORMAL/post) */
    SubSubscription create(SubSubscription body);

    /** 修改订阅(含订阅脚本) */
    void update(Long id, SubSubscription body);

    /** 切换订阅状态(0正常/1待审核/2停止/3脚本错误/4推送错误/5错误中止) */
    void updateStatus(Long id, Integer status);

    /** 删除订阅 */
    void delete(Long id);

    /** 旧 cmpp_source_subscribe 幂等导入; sourceIdMap 为数据源 oldId->newId 映射 */
    Map<String, Object> importSubscriptions(List<Map<String, Object>> subscriptions, Map<Long, Long> sourceIdMap);
}
