package com.cmpp.business.subscription.service;

import com.cmpp.business.subscription.entity.SubPushLog;
import com.cmpp.common.result.PageResult;

import java.util.Map;

/**
 * 数据订阅运行时推送服务(阶段 9b-4)。
 * <p>对齐旧 source.SubscribeService / SubscribeHandler / SubscribeDataReplay:
 * 表单提交后自动触发、订阅脚本过滤、HTTP 回调重试、状态机与错误计数、历史数据回放、推送审计。</p>
 *
 * @author licx 2026-12 全新重构
 */
public interface SubPushService {

    /** 表单数据提交后入口(由 FormDataHook.afterSubmit 异步调用) */
    void triggerByForm(Long formId, Long nodeId, Long recordId, Map<String, Object> data);

    /** 手动测试推送(同步返回结果, 不污染订阅正式状态) */
    Map<String, Object> testPush(Long subId, Long recordId, Map<String, Object> mockData);

    /** 启动历史数据回放(异步), 返回 replayId */
    Map<String, Object> startReplay(Long subId, Long startId, Long endId);

    /** 查询回放进度 */
    Map<String, Object> replayStatus(String replayId);

    /** 推送审计日志分页 */
    PageResult<SubPushLog> pageLogs(long pageNum, long pageSize, Long subscriptionId, Long sourceId, String status);
}
