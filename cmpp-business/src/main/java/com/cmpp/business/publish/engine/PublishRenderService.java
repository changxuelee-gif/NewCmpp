package com.cmpp.business.publish.engine;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.content.entity.Content;
import com.cmpp.business.content.mapper.ContentMapper;
import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.cmpp.business.publish.entity.PageDef;
import com.cmpp.business.publish.entity.PageAccessLog;
import com.cmpp.business.publish.entity.TemplateDef;
import com.cmpp.business.publish.mapper.PageAccessLogMapper;
import com.cmpp.business.publish.mapper.PageDefMapper;
import com.cmpp.business.publish.mapper.TemplateDefMapper;
import com.cmpp.business.script.engine.ScriptSandboxExecutor;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.mapper.ScriptDefMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import freemarker.template.Configuration;
import freemarker.template.DefaultObjectWrapperBuilder;
import freemarker.template.Template;
import freemarker.template.TemplateExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.StringReader;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 动态发布统一渲染管线(阶段8, 方案 4.5)。
 * <p>开发者: licx 2026-12。单体阶段在 cmpp-business 内重建旧 dynetty/dynweb 的运行时职责:
 * <pre>
 *   URL/编码匹配已发布 page_def
 *     -> 装配数据池(请求参数 + env 上下文 + 内置已发布内容 + 绑定的数据池脚本)
 *     -> 取绑定模板 template_def.content(FreeMarker)
 *     -> FreeMarker 渲染(等价旧 FreeMarkerHelper.process2)
 *     -> 本地 TTL 缓存(cache_seconds)
 *     -> 异步容错落 page_access_log(PV/耗时/缓存命中)
 * </pre>
 * 旧系统"后台推送到独立前端服务器"的推送动作在阶段10 拆独立服务时再恢复; 本阶段单体直接渲染。</p>
 *
 * @author licx
 */
@Service
public class PublishRenderService {

    private static final Logger log = LoggerFactory.getLogger(PublishRenderService.class);

    private final PageDefMapper pageMapper;
    private final TemplateDefMapper templateMapper;
    private final ScriptDefMapper scriptDefMapper;
    private final ContentMapper contentMapper;
    private final ScriptSandboxExecutor sandbox;
    private final Configuration freemarker;
    private final PublishCacheManager cacheManager;
    private final PageAccessLogMapper accessLogMapper;
    private final NodeEnvService nodeEnvService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PublishRenderService(PageDefMapper pageMapper, TemplateDefMapper templateMapper,
                                ScriptDefMapper scriptDefMapper, ContentMapper contentMapper,
                                ScriptSandboxExecutor sandbox,
                                PublishCacheManager cacheManager, PageAccessLogMapper accessLogMapper,
                                NodeEnvService nodeEnvService) {
        this.pageMapper = pageMapper;
        this.templateMapper = templateMapper;
        this.scriptDefMapper = scriptDefMapper;
        this.contentMapper = contentMapper;
        this.sandbox = sandbox;
        // 自建 FreeMarker Configuration, 避免与 Spring Boot FreeMarkerAutoConfiguration 的
        // freeMarkerConfiguration Bean 冲突(本工程仅用 freemarker 核心, 不引入 starter)
        this.freemarker = buildConfiguration();
        this.cacheManager = cacheManager;
        this.accessLogMapper = accessLogMapper;
        // 阶段10b: 节点环境运行时服务, 供 <@env nodeId var> 指令与 ${env.xxx} 复合模型取值
        this.nodeEnvService = nodeEnvService;
    }

    /** 构建 FreeMarker 配置: 模板存库, StringReader 内联渲染(等价旧 FreeMarkerHelper.process2) */
    private static Configuration buildConfiguration() {
        Configuration cfg = new Configuration(Configuration.VERSION_2_3_33);
        cfg.setDefaultEncoding("UTF-8");
        cfg.setNumberFormat("#");
        cfg.setObjectWrapper(new DefaultObjectWrapperBuilder(Configuration.VERSION_2_3_33).build());
        cfg.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        cfg.setLogTemplateExceptions(false);
        cfg.setWrapUncheckedExceptions(true);
        cfg.setAPIBuiltinEnabled(true);
        return cfg;
    }

    /** 渲染结果(Controller 据此写状态码与 HTML) */
    public static class RenderResult {
        public String html;
        public int statusCode = 200;
        public boolean cacheHit;
        public long costMs;
        public String pageCode;
        public String pageName;
        public String error;
    }

    /** 按页面业务编码渲染: GET /p/{code} */
    public RenderResult renderByCode(String code, Map<String, String> params, HttpServletRequest request) {
        // 匿名运行时只渲染已发布(status=1)页面; 草稿/下线返回 404, 后台预览走模板预览接口
        PageDef page = pageMapper.selectOne(new LambdaQueryWrapper<PageDef>()
                .eq(PageDef::getPageCode, code).eq(PageDef::getStatus, 1).last("limit 1"));
        if (page == null) {
            return notFound(code);
        }
        return doRender(page, params, request);
    }

    /** 按旧 URL 精确匹配渲染: GET /portal/render?path=/fm/read/...html */
    public RenderResult renderByPath(String path, Map<String, String> params, HttpServletRequest request) {
        if (!StringUtils.hasText(path)) {
            return notFound("");
        }
        PageDef page = pageMapper.selectOne(new LambdaQueryWrapper<PageDef>()
                .eq(PageDef::getPageUrl, path).eq(PageDef::getStatus, 1).last("limit 1"));
        if (page == null) {
            return notFound(path);
        }
        return doRender(page, params, request);
    }

    /** 后台模板预览: 直接渲染任意模板字符串 + 传入 JSON 数据(不入库、不走页面定义) */
    public String previewTemplate(String templateContent, Map<String, Object> data) throws Exception {
        Map<String, Object> pool = data == null ? new LinkedHashMap<>() : new LinkedHashMap<>(data);
        // 预览兜底上下文: 模拟运行时 env(页面名/编码/节点/时间), 保证依赖 ${env.xxx} 的模板开箱可渲染;
        // 若调用方传入 env, 则在默认值基础上合并覆盖(用户值优先)。开发者 licx 2026-12
        Map<String, Object> previewEnv = new LinkedHashMap<>();
        previewEnv.put("preview", true);
        previewEnv.put("pageName", "预览页面");
        previewEnv.put("pageCode", "preview");
        previewEnv.put("nodeId", 0);
        previewEnv.put("time", LocalDateTime.now().toString());
        Object userEnv = pool.get("env");
        if (userEnv instanceof Map<?, ?> userEnvMap) {
            for (Map.Entry<?, ?> e : userEnvMap.entrySet()) {
                if (e.getKey() != null) {
                    previewEnv.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
        }
        // 阶段10b: env 为复合模型(hash 运行时上下文 + <@env> 指令), 与旧 FreeMarkerHelper 注册名一致
        pool.put("env", new EnvDirectiveModel(nodeEnvService, previewEnv, 0L, freemarker.getObjectWrapper()));
        // 兜底示例内容列表, 避免模板 <#if contentList?size gt 0> 在未传数据时抛变量缺失
        if (!pool.containsKey("contentList")) {
            pool.put("contentList", java.util.List.of(
                    java.util.Map.of("id", "1", "title", "示例内容一", "summary", "预览数据, 可在左侧 JSON 中修改"),
                    java.util.Map.of("id", "2", "title", "示例内容二", "summary", "模板渲染结果实时更新")));
        }
        Template t = new Template("template-preview", new StringReader(templateContent), freemarker);
        StringWriter out = new StringWriter();
        t.process(pool, out);
        return out.toString();
    }

    // ============================ 内部管线 ============================

    private RenderResult doRender(PageDef page, Map<String, String> params, HttpServletRequest request) {
        long start = System.currentTimeMillis();
        RenderResult r = new RenderResult();
        r.pageCode = page.getPageCode();
        r.pageName = page.getPageName();

        String cacheKey = page.getId() + ":" + canonicalQuery(params);
        // 1. 缓存命中
        if (page.getCacheSeconds() != null && page.getCacheSeconds() > 0) {
            String cached = cacheManager.get(cacheKey);
            if (cached != null) {
                r.html = cached;
                r.statusCode = 200;
                r.cacheHit = true;
                r.costMs = System.currentTimeMillis() - start;
                saveAccessLog(page, request, r, true, 200);
                return r;
            }
        }

        // 2. 装配数据池 + 3. FreeMarker 渲染
        try {
            Map<String, Object> dataPool = buildDataPool(page, params, request);
            TemplateDef tpl = page.getTemplateId() == null ? null : templateMapper.selectById(page.getTemplateId());
            if (tpl == null || !StringUtils.hasText(tpl.getContent())) {
                throw new IllegalStateException("页面[" + page.getPageCode() + "]未绑定有效模板(template_id=" + page.getTemplateId() + ")");
            }
            Template fmTemplate = new Template("page-" + page.getId(), new StringReader(tpl.getContent()), freemarker);
            StringWriter out = new StringWriter();
            fmTemplate.process(dataPool, out);
            String html = out.toString();

            if (page.getCacheSeconds() != null && page.getCacheSeconds() > 0) {
                cacheManager.put(cacheKey, html, page.getCacheSeconds(), page.getId(), page.getPageCode());
            }
            r.html = html;
            r.statusCode = 200;
            r.cacheHit = false;
        } catch (Exception e) {
            log.warn("[阶段8] 页面渲染失败 code={}: {}", page.getPageCode(), e.getMessage(), e);
            r.statusCode = 500;
            r.error = e.getMessage();
            r.html = errorHtml(page, e);
        }

        r.costMs = System.currentTimeMillis() - start;
        saveAccessLog(page, request, r, r.cacheHit, r.statusCode);
        return r;
    }

    /** 装配数据池: 请求参数 + env + 内置内容 + 数据池脚本返回值 */
    @SuppressWarnings("unchecked")
    private Map<String, Object> buildDataPool(PageDef page, Map<String, String> params, HttpServletRequest request) {
        Map<String, Object> pool = new LinkedHashMap<>();
        if (params != null) {
            pool.putAll(params);
        }

        // 运行时上下文 env(模板中 ${env.ip} / ${env.path} 等); 阶段10b 起 env 为复合模型:
        // 既支持 ${env.pageName} hash 取值, 也支持旧模板 <@env nodeId="19001" var="key"/> 指令取节点环境变量
        Map<String, Object> runtimeEnv = new LinkedHashMap<>();
        runtimeEnv.put("pageCode", page.getPageCode());
        runtimeEnv.put("pageName", page.getPageName());
        runtimeEnv.put("pageUrl", page.getPageUrl());
        runtimeEnv.put("domain", page.getDomain());
        runtimeEnv.put("nodeId", page.getNodeId());
        runtimeEnv.put("path", request == null ? "" : request.getRequestURI());
        runtimeEnv.put("query", request == null ? "" : request.getQueryString());
        runtimeEnv.put("ip", clientIp(request));
        runtimeEnv.put("time", LocalDateTime.now().toString());
        pool.put("env", new EnvDirectiveModel(nodeEnvService, runtimeEnv, page.getNodeId(), freemarker.getObjectWrapper()));

        // 内置已发布内容列表: 零脚本时模板也可直接遍历 contentList(按节点过滤, 最近 10 条)
        try {
            LambdaQueryWrapper<Content> cw = new LambdaQueryWrapper<>();
            cw.eq(Content::getStatus, 2);
            if (page.getNodeId() != null) {
                cw.eq(Content::getNodeId, page.getNodeId());
            }
            cw.orderByDesc(Content::getPublishTime).last("limit 10");
            pool.put("contentList", contentMapper.selectList(cw));
        } catch (Exception e) {
            log.warn("[阶段8] 内置内容装配失败 code={}: {}", page.getPageCode(), e.getMessage());
        }

        // 绑定的数据池脚本(旧 dynPage 类型): 复用阶段7 Rhino 沙箱, 脚本 return JSON 字符串则合并进数据池
        if (page.getDataScriptId() != null) {
            ScriptDef sd = scriptDefMapper.selectById(page.getDataScriptId());
            if (sd != null && sd.getStatus() != null && sd.getStatus() == 1 && StringUtils.hasText(sd.getContent())) {
                ScriptSandboxExecutor.ExecResult er = sandbox.execute(sd.getContent(), pool, 3000L);
                if ("SUCCESS".equals(er.status)) {
                    String txt = er.resultText == null ? "" : er.resultText.trim();
                    if (txt.startsWith("{")) {
                        try {
                            Map<String, Object> extra = objectMapper.readValue(txt, Map.class);
                            pool.putAll(extra);
                        } catch (Exception parseEx) {
                            pool.put("scriptResult", txt);
                        }
                    } else if (!txt.isEmpty()) {
                        pool.put("scriptResult", txt);
                    }
                } else {
                    // 脚本失败不阻断页面渲染, 模板可通过 scriptError 提示; 错误详情进日志
                    pool.put("scriptError", er.errorMessage);
                    log.warn("[阶段8] 数据池脚本执行失败 code={} scriptId={}: {}", page.getPageCode(), page.getDataScriptId(), er.errorMessage);
                }
            }
        }
        return pool;
    }

    /** 访问日志落库(失败不影响响应) */
    private void saveAccessLog(PageDef page, HttpServletRequest request, RenderResult r, boolean cacheHit, int statusCode) {
        try {
            PageAccessLog logEntry = new PageAccessLog();
            logEntry.setPageId(page.getId());
            logEntry.setPageCode(page.getPageCode());
            logEntry.setPageUrl(page.getPageUrl());
            logEntry.setClientIp(clientIp(request));
            logEntry.setUserAgent(request == null ? null : request.getHeader("User-Agent"));
            logEntry.setCostMs(r.costMs);
            logEntry.setCacheHit(cacheHit ? 1 : 0);
            logEntry.setStatusCode(statusCode);
            logEntry.setAccessTime(LocalDateTime.now());
            accessLogMapper.insert(logEntry);
        } catch (Exception e) {
            log.warn("[阶段8] 访问日志落库失败: {}", e.getMessage());
        }
    }

    private String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "";
        }
        String ip = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(ip) && !"unknown".equalsIgnoreCase(ip)) {
            return ip.split(",")[0].trim();
        }
        ip = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(ip) && !"unknown".equalsIgnoreCase(ip)) {
            return ip.trim();
        }
        return request.getRemoteAddr();
    }

    /** 规范化查询串用于缓存 key(参数名排序, 忽略空值) */
    private String canonicalQuery(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder();
        sorted.forEach((k, v) -> {
            if (v != null && !v.isEmpty()) {
                sb.append(k).append('=').append(v).append('&');
            }
        });
        return sb.toString();
    }

    private RenderResult notFound(String code) {
        RenderResult r = new RenderResult();
        r.statusCode = 404;
        r.pageCode = code;
        r.html = "<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'><title>页面不存在</title></head>"
                + "<body style='font-family:sans-serif;text-align:center;padding:80px;color:#334155'>"
                + "<h2>404 - 页面不存在或未发布</h2><p>编码/路径: " + escape(code) + "</p>"
                + "<p style='color:#94a3b8'>CMPP 动态发布运行时(阶段8)</p></body></html>";
        return r;
    }

    private String errorHtml(PageDef page, Exception e) {
        return "<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'><title>页面渲染异常</title></head>"
                + "<body style='font-family:sans-serif;padding:40px;color:#b91c1c'>"
                + "<h2>页面渲染异常: " + escape(page.getPageName()) + "</h2>"
                + "<pre style='background:#fef2f2;padding:16px;border-radius:8px;white-space:pre-wrap'>"
                + escape(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + "</pre>"
                + "<p style='color:#94a3b8'>请在后台「动态发布-页面管理」检查模板绑定与数据池脚本。</p></body></html>";
    }

    private String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
