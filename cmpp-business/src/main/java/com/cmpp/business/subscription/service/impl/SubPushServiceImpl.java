package com.cmpp.business.subscription.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.mapper.FormDataMapper;
import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.service.ScriptExecService;
import com.cmpp.business.subscription.entity.SubPushLog;
import com.cmpp.business.subscription.entity.SubSource;
import com.cmpp.business.subscription.entity.SubSubscription;
import com.cmpp.business.subscription.mapper.SubPushLogMapper;
import com.cmpp.business.subscription.mapper.SubSourceMapper;
import com.cmpp.business.subscription.mapper.SubSubscriptionMapper;
import com.cmpp.business.subscription.service.SubPushService;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 订阅推送运行时引擎实现(阶段 9b-4)。
 * <p>完整平移旧 SubscribeHandler 行为:</p>
 * <ol>
 *   <li>按 formId+nodeId 找数据源, 仅处理 NORMAL(0)/SCRIPT_ERROR(3)/PUSH_ERROR(4) 订阅;</li>
 *   <li>执行订阅脚本, 脚本返回 {"push":true,"fields":[...]} 决定是否推送与推送字段
 *       (旧系统通过 dataPool.subscribe_ret/subscribe_plist 回写, 新系统改为脚本返回 JSON, 更易沙箱隔离);</li>
 *   <li>按字段组装参数, GET 拼 query / POST 表单编码, 失败重试 retryCount 次;</li>
 *   <li>成功置 NORMAL 并更新 lastPushDate; 脚本失败置 SCRIPT_ERROR、推送失败置 PUSH_ERROR,
 *       连续失败达 errorCount 次自动置 ERROR_STOP(5);</li>
 *   <li>每次推送落 sub_push_log(替代旧 OSCache 内存统计); 数据回放 isReplay=true 不回写订阅状态。</li>
 * </ol>
 *
 * @author licx 2026-12 全新重构
 */
@Slf4j
@Service
public class SubPushServiceImpl implements SubPushService {

    private final SubSourceMapper sourceMapper;
    private final SubSubscriptionMapper subscriptionMapper;
    private final SubPushLogMapper pushLogMapper;
    private final FormDataMapper formDataMapper;
    private final ScriptExecService scriptExecService;
    private final ObjectMapper objectMapper;

    /** 连续失败自动中止阈值(旧 cmpp.subscribe.error.count) */
    @Value("${cmpp.subscribe.error.count:5}")
    private int errorCount;
    /** 推送重试间隔毫秒(旧系统固定 10s, 新系统缩短为 2s 可配) */
    @Value("${cmpp.subscribe.retry.interval.ms:2000}")
    private long retryIntervalMs;

    /** 自动触发线程池(守护线程, 不阻塞表单提交) */
    private final ExecutorService triggerPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "sub-trigger-" + System.nanoTime());
        t.setDaemon(true);
        return t;
    });
    /** 数据回放线程池 */
    private final ExecutorService replayPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "sub-replay-" + System.nanoTime());
        t.setDaemon(true);
        return t;
    });

    /** 内存连续失败计数: [0]=脚本失败 [1]=推送失败; 重启清零, 持久化以 sub_push_log 为准 */
    private final Map<Long, int[]> failCounter = new ConcurrentHashMap<>();
    /** 回放进度表 replayId -> 进度 */
    private final Map<String, ReplayProgress> replayProgress = new ConcurrentHashMap<>();

    /** JDK17 内置 HttpClient, 显式禁用系统代理(回调均为内网/公网直连) */
    private final HttpClient httpClient = HttpClient.newBuilder()
            .proxy(ProxySelector.of(null))
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public SubPushServiceImpl(SubSourceMapper sourceMapper,
                              SubSubscriptionMapper subscriptionMapper,
                              SubPushLogMapper pushLogMapper,
                              FormDataMapper formDataMapper,
                              ScriptExecService scriptExecService,
                              ObjectMapper objectMapper) {
        this.sourceMapper = sourceMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.pushLogMapper = pushLogMapper;
        this.formDataMapper = formDataMapper;
        this.scriptExecService = scriptExecService;
        this.objectMapper = objectMapper;
    }

    // ============================ 表单提交自动触发 ============================

    @Override
    public void triggerByForm(Long formId, Long nodeId, Long recordId, Map<String, Object> data) {
        if (formId == null) {
            return;
        }
        triggerPool.submit(() -> {
            try {
                // 旧 SubscribeHandler.run: 按 formId+nodeId 查数据源
                List<SubSource> sources = sourceMapper.selectList(new LambdaQueryWrapper<SubSource>()
                        .eq(SubSource::getFormId, formId));
                for (SubSource source : sources) {
                    List<SubSubscription> subs = subscriptionMapper.selectList(new LambdaQueryWrapper<SubSubscription>()
                            .eq(SubSubscription::getSourceId, source.getId())
                            .in(SubSubscription::getStatus, 0, 3, 4));
                    for (SubSubscription sub : subs) {
                        try {
                            pushOne(sub, formId, data, "AUTO", false);
                        } catch (Exception e) {
                            log.error("订阅自动推送异常 subId={}: {}", sub.getId(), e.getMessage(), e);
                        }
                    }
                }
            } catch (Exception e) {
                log.error("订阅触发失败 formId={}: {}", formId, e.getMessage(), e);
            }
        });
    }

    // ============================ 手动测试 ============================

    @Override
    public Map<String, Object> testPush(Long subId, Long recordId, Map<String, Object> mockData) {
        SubSubscription sub = subscriptionMapper.selectById(subId);
        if (sub == null) {
            throw new IllegalArgumentException("订阅不存在: " + subId);
        }
        SubSource source = sourceMapper.selectById(sub.getSourceId());
        Long formId = source == null ? null : source.getFormId();
        Map<String, Object> record = mockData;
        if (record == null && recordId != null) {
            record = loadFormRecord(formId, recordId);
        }
        if (record == null) {
            record = new HashMap<>();
        }
        if (recordId != null) {
            record.putIfAbsent("id", recordId);
        }
        // TEST 不回写订阅正式状态(避免测试失败污染状态机), 但落审计日志
        return pushOne(sub, formId, record, "TEST", true);
    }

    // ============================ 数据回放 ============================

    @Override
    public Map<String, Object> startReplay(Long subId, Long startId, Long endId) {
        SubSubscription sub = subscriptionMapper.selectById(subId);
        if (sub == null) {
            throw new IllegalArgumentException("订阅不存在: " + subId);
        }
        SubSource source = sourceMapper.selectById(sub.getSourceId());
        if (source == null || source.getFormId() == null) {
            throw new IllegalArgumentException("数据源未绑定表单, 无法回放");
        }
        Long formId = source.getFormId();
        String replayId = "rp_" + subId + "_" + System.currentTimeMillis();
        ReplayProgress progress = new ReplayProgress();
        progress.setReplayId(replayId);
        replayProgress.put(replayId, progress);

        replayPool.submit(() -> runReplay(replayId, sub, formId, startId, endId, progress));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("replayId", replayId);
        result.put("status", "RUNNING");
        return result;
    }

    private void runReplay(String replayId, SubSubscription sub, Long formId, Long startId, Long endId,
                           ReplayProgress p) {
        try {
            // 总数(区间内)
            LambdaQueryWrapper<FormData> countW = new LambdaQueryWrapper<FormData>()
                    .eq(FormData::getFormId, formId);
            if (startId != null) {
                countW.ge(FormData::getId, startId);
            }
            if (endId != null) {
                countW.le(FormData::getId, endId);
            }
            p.setTotal(formDataMapper.selectCount(countW));

            long lastId = 0L;
            int batch = 100;
            while (true) {
                LambdaQueryWrapper<FormData> w = new LambdaQueryWrapper<FormData>()
                        .eq(FormData::getFormId, formId)
                        .gt(FormData::getId, lastId)
                        .orderByAsc(FormData::getId)
                        .last("LIMIT " + batch);
                if (startId != null) {
                    w.ge(FormData::getId, startId);
                }
                if (endId != null) {
                    w.le(FormData::getId, endId);
                }
                List<FormData> batchList = formDataMapper.selectList(w);
                if (batchList.isEmpty()) {
                    break;
                }
                for (FormData fd : batchList) {
                    lastId = fd.getId();
                    p.setLastId(lastId);
                    try {
                        Map<String, Object> record = parseDataJson(fd.getDataJson());
                        record.putIfAbsent("id", fd.getId());
                        Map<String, Object> r = pushOne(sub, formId, record, "REPLAY", true);
                        p.setProcessed(p.getProcessed() + 1);
                        if (Boolean.TRUE.equals(r.get("success"))) {
                            p.setSuccess(p.getSuccess() + 1);
                        } else if (!Boolean.TRUE.equals(r.get("skipped"))) {
                            p.setFail(p.getFail() + 1);
                        }
                    } catch (Exception e) {
                        p.setFail(p.getFail() + 1);
                        log.error("回放记录异常 subId={} recordId={}: {}", sub.getId(), fd.getId(), e.getMessage());
                    }
                    Thread.sleep(10L); // 对齐旧 SubscribeDataReplay 每条 10ms 节流
                }
                if (batchList.size() < batch) {
                    break;
                }
            }
            p.setStatus("DONE");
        } catch (Exception e) {
            p.setStatus("ERROR");
            p.setError(e.getMessage());
            log.error("数据回放失败 replayId={}: {}", replayId, e.getMessage(), e);
        } finally {
            p.setEndTime(LocalDateTime.now());
        }
    }

    @Override
    public Map<String, Object> replayStatus(String replayId) {
        ReplayProgress p = replayProgress.get(replayId);
        Map<String, Object> m = new LinkedHashMap<>();
        if (p == null) {
            m.put("status", "NOT_FOUND");
            m.put("message", "回放任务不存在或已过期(服务重启后内存进度清空)");
            return m;
        }
        m.put("replayId", p.getReplayId());
        m.put("status", p.getStatus());
        m.put("total", p.getTotal());
        m.put("processed", p.getProcessed());
        m.put("success", p.getSuccess());
        m.put("fail", p.getFail());
        m.put("lastId", p.getLastId());
        m.put("startTime", p.getStartTime());
        m.put("endTime", p.getEndTime());
        m.put("error", p.getError());
        return m;
    }

    // ============================ 审计日志 ============================

    @Override
    public PageResult<SubPushLog> pageLogs(long pageNum, long pageSize, Long subscriptionId, Long sourceId, String status) {
        LambdaQueryWrapper<SubPushLog> w = new LambdaQueryWrapper<>();
        if (subscriptionId != null) {
            w.eq(SubPushLog::getSubscriptionId, subscriptionId);
        }
        if (sourceId != null) {
            w.eq(SubPushLog::getSourceId, sourceId);
        }
        if (StringUtils.hasText(status)) {
            w.eq(SubPushLog::getStatus, status);
        }
        w.orderByDesc(SubPushLog::getId);
        return PageResult.of(pushLogMapper.selectPage(new Page<>(pageNum, pageSize), w));
    }

    // ============================ 核心推送 ============================

    /**
     * 执行一次订阅推送。
     *
     * @param replay true=数据回放/手动测试, 不回写订阅状态机; false=自动触发, 回写状态与 lastPushDate
     * @return 结果 Map(success/skipped/statusCode/costMs/responseBody/errorMessage/requestUrl/requestParams)
     */
    public Map<String, Object> pushOne(SubSubscription sub, Long formId, Map<String, Object> record,
                                       String triggerType, boolean replay) {
        long start = System.currentTimeMillis();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subscriptionId", sub.getId());
        result.put("triggerType", triggerType);
        if (record == null) {
            record = new HashMap<>();
        }

        // 1) 订阅脚本过滤(可选)
        List<String> scriptFields = null;
        boolean scriptPush = true;
        String scriptError = null;
        if (StringUtils.hasText(sub.getScriptContent())) {
            try {
                ScriptExecDTO dto = new ScriptExecDTO();
                dto.setCode(sub.getScriptContent());
                dto.setParamsJson(objectMapper.writeValueAsString(record));
                dto.setTriggerType("RUN");
                dto.setTimeoutMs(10000L);
                ScriptExecLog execLog = scriptExecService.execute(dto, null, "subscription");
                if ("FAIL".equals(execLog.getStatus())) {
                    scriptError = execLog.getErrorMessage();
                } else {
                    JsonNode ret = parseScriptResult(execLog.getResultText());
                    if (ret != null) {
                        if (ret.has("push")) {
                            scriptPush = ret.get("push").asBoolean(true);
                        }
                        if (ret.has("fields") && ret.get("fields").isArray()) {
                            scriptFields = new ArrayList<>();
                            for (JsonNode f : ret.get("fields")) {
                                if (StringUtils.hasText(f.asText())) {
                                    scriptFields.add(f.asText());
                                }
                            }
                        }
                    }
                }
            } catch (Exception e) {
                scriptError = e.getMessage();
            }
        }

        // 脚本执行异常 -> SCRIPT_ERROR
        if (scriptError != null) {
            long cost = System.currentTimeMillis() - start;
            writeLog(sub, formId, record, triggerType, null, null, null, null, null, cost,
                    "SCRIPT_ERROR", abbreviate(scriptError, 2000));
            if (!replay) {
                handleScriptError(sub);
            }
            result.put("success", false);
            result.put("scriptError", scriptError);
            result.put("costMs", cost);
            return result;
        }

        // 脚本判定不推送(对齐旧 subscribe_ret=false 直接返回, 不写日志)
        if (!scriptPush) {
            result.put("success", true);
            result.put("skipped", true);
            return result;
        }

        // 2) 确定推送字段: 脚本 fields > 订阅 field_list > 记录全部字段
        List<String> pushFields = scriptFields;
        if (pushFields == null || pushFields.isEmpty()) {
            if (StringUtils.hasText(sub.getFieldList())) {
                try {
                    pushFields = objectMapper.readValue(sub.getFieldList(), new TypeReference<List<String>>() {
                    });
                } catch (Exception ignore) {
                    pushFields = null;
                }
            }
        }
        if (pushFields == null || pushFields.isEmpty()) {
            pushFields = new ArrayList<>(record.keySet());
        }
        Map<String, String> paramMap = new LinkedHashMap<>();
        for (String f : pushFields) {
            Object v = record.get(f);
            if (v != null) {
                paramMap.put(f, v.toString());
            }
        }

        // 3) 组装请求
        String method = StringUtils.hasText(sub.getMethod()) ? sub.getMethod().toLowerCase() : "post";
        String url = sub.getCallBackUrl();
        String requestParams;
        HttpRequest request;
        if (url != null && url.startsWith("dyn://")) {
            // dyn:// 动态前端推送依赖阶段10 DynamicConfig(svrIp/svrPath), 暂不支持
            long cost = System.currentTimeMillis() - start;
            String err = "dyn:// 动态前端推送将在阶段10 动态发布模块接入(当前仅支持 http/https 回调)";
            writeLog(sub, formId, record, triggerType, url, method, null, null, null, cost, "FAIL", err);
            if (!replay) {
                handlePushError(sub);
            }
            result.put("success", false);
            result.put("errorMessage", err);
            result.put("costMs", cost);
            return result;
        }
        try {
            if ("get".equals(method)) {
                StringBuilder qs = new StringBuilder();
                for (Map.Entry<String, String> e : paramMap.entrySet()) {
                    if (qs.length() > 0) {
                        qs.append("&");
                    }
                    qs.append(enc(e.getKey())).append("=").append(enc(e.getValue()));
                }
                String fullUrl = url + (url.contains("?") ? "&" : "?") + qs;
                requestParams = qs.toString();
                request = HttpRequest.newBuilder(URI.create(fullUrl))
                        .timeout(Duration.ofSeconds(10))
                        .GET().build();
                url = fullUrl;
            } else {
                StringBuilder body = new StringBuilder();
                for (Map.Entry<String, String> e : paramMap.entrySet()) {
                    if (body.length() > 0) {
                        body.append("&");
                    }
                    body.append(enc(e.getKey())).append("=").append(enc(e.getValue()));
                }
                requestParams = body.toString();
                request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                        .build();
            }
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            String err = "请求构造失败: " + e.getMessage();
            writeLog(sub, formId, record, triggerType, url, method, null, null, null, cost, "FAIL", err);
            if (!replay) {
                handlePushError(sub);
            }
            result.put("success", false);
            result.put("errorMessage", err);
            result.put("costMs", cost);
            return result;
        }

        // 4) 重试发送(对齐旧 retry_count, 异常间隔重试)
        int attempts = Math.max(1, sub.getRetryCount() == null ? 3 : sub.getRetryCount());
        int statusCode = 0;
        String responseBody = null;
        String lastErr = null;
        boolean ok = false;
        for (int i = 0; i < attempts; i++) {
            try {
                HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                statusCode = resp.statusCode();
                responseBody = resp.body();
                if (statusCode < 400) {
                    ok = true;
                    break;
                }
                lastErr = "HTTP " + statusCode;
            } catch (Exception e) {
                lastErr = e.getMessage();
            }
            if (i < attempts - 1) {
                try {
                    Thread.sleep(retryIntervalMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        long cost = System.currentTimeMillis() - start;
        if (ok) {
            // 5a) 成功: 落审计 + 回写 NORMAL/lastPushDate(回放不回写)
            writeLog(sub, formId, record, triggerType, url, method, requestParams, statusCode,
                    responseBody, cost, "SUCCESS", null);
            if (!replay) {
                subscriptionMapper.update(null, new LambdaUpdateWrapper<SubSubscription>()
                        .eq(SubSubscription::getId, sub.getId())
                        .set(SubSubscription::getStatus, 0)
                        .set(SubSubscription::getLastPushDate, LocalDateTime.now()));
                failCounter.remove(sub.getId());
            }
            result.put("success", true);
            result.put("statusCode", statusCode);
            result.put("responseBody", abbreviate(responseBody, 2000));
            result.put("costMs", cost);
        } else {
            // 5b) 失败: 落审计 + 状态机 PUSH_ERROR/ERROR_STOP(回放不回写)
            writeLog(sub, formId, record, triggerType, url, method, requestParams, statusCode,
                    responseBody, cost, "FAIL", abbreviate(lastErr, 2000));
            if (!replay) {
                handlePushError(sub);
            }
            result.put("success", false);
            result.put("statusCode", statusCode);
            result.put("responseBody", abbreviate(responseBody, 2000));
            result.put("errorMessage", lastErr);
            result.put("costMs", cost);
        }
        return result;
    }

    /** 脚本连续失败计数与状态机(对齐旧 processResult result=1) */
    private void handleScriptError(SubSubscription sub) {
        int[] c = failCounter.computeIfAbsent(sub.getId(), k -> new int[2]);
        int scriptFail = ++c[0];
        int newStatus = scriptFail >= errorCount ? 5 : 3;
        subscriptionMapper.update(null, new LambdaUpdateWrapper<SubSubscription>()
                .eq(SubSubscription::getId, sub.getId())
                .set(SubSubscription::getStatus, newStatus));
        sub.setStatus(newStatus);
    }

    /** 推送连续失败计数与状态机(对齐旧 processResult result=2) */
    private void handlePushError(SubSubscription sub) {
        int[] c = failCounter.computeIfAbsent(sub.getId(), k -> new int[2]);
        int pushFail = ++c[1];
        int newStatus = pushFail >= errorCount ? 5 : 4;
        subscriptionMapper.update(null, new LambdaUpdateWrapper<SubSubscription>()
                .eq(SubSubscription::getId, sub.getId())
                .set(SubSubscription::getStatus, newStatus));
        sub.setStatus(newStatus);
    }

    /** 写推送审计日志 */
    private void writeLog(SubSubscription sub, Long formId, Map<String, Object> record, String triggerType,
                          String url, String method, String params, Integer statusCode, String body,
                          long costMs, String status, String error) {
        try {
            SubPushLog log = new SubPushLog();
            log.setSubscriptionId(sub.getId());
            log.setSourceId(sub.getSourceId());
            log.setFormId(formId);
            Object rid = record == null ? null : record.get("id");
            log.setRecordId(rid == null ? null : rid.toString());
            log.setTriggerType(triggerType);
            log.setRequestUrl(abbreviate(url, 500));
            log.setRequestMethod(method);
            log.setRequestParams(abbreviate(params, 4000));
            log.setResponseStatus(statusCode);
            log.setResponseBody(abbreviate(body, 4000));
            log.setCostMs(costMs);
            log.setStatus(status);
            log.setErrorMessage(abbreviate(error, 2000));
            pushLogMapper.insert(log);
        } catch (Exception e) {
            log.warn("写推送审计日志失败 subId={}: {}", sub.getId(), e.getMessage());
        }
    }

    /** 解析脚本返回 JSON(兼容对象/JSON 字符串两种形态) */
    private JsonNode parseScriptResult(String resultText) {
        if (!StringUtils.hasText(resultText)) {
            return null;
        }
        String t = resultText.trim();
        if (!t.startsWith("{") && !t.startsWith("\"")) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(t);
            if (node.isTextual()) {
                node = objectMapper.readTree(node.asText());
            }
            return node.isObject() ? node : null;
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> loadFormRecord(Long formId, Long recordId) {
        if (formId == null || recordId == null) {
            return null;
        }
        FormData fd = formDataMapper.selectById(recordId);
        if (fd == null || !formId.equals(fd.getFormId())) {
            return null;
        }
        Map<String, Object> data = parseDataJson(fd.getDataJson());
        data.putIfAbsent("id", fd.getId());
        return data;
    }

    private Map<String, Object> parseDataJson(String json) {
        if (!StringUtils.hasText(json)) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    private static String abbreviate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 回放进度(内存态, 服务重启清空; 推送明细持久化在 sub_push_log) */
    @Data
    public static class ReplayProgress {
        private String replayId;
        private String status = "RUNNING";
        private long total;
        private long processed;
        private long success;
        private long fail;
        private Long lastId;
        private LocalDateTime startTime = LocalDateTime.now();
        private LocalDateTime endTime;
        private String error;
    }
}
