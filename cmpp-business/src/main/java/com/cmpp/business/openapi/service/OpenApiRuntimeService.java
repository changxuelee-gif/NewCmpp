package com.cmpp.business.openapi.service;

import com.cmpp.business.openapi.entity.OpenApiCallLog;
import com.cmpp.business.openapi.entity.OpenInterface;
import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.service.ScriptExecService;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import freemarker.template.Configuration;
import freemarker.template.DefaultObjectWrapperBuilder;
import freemarker.template.Template;
import freemarker.template.TemplateExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.StringReader;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 开放接口运行时服务(阶段 9b-3)。
 * <p>对齐旧 InterfaceAction + InterfaceInterceptor + RunTimeAuthorizationInterceptor 的运行时语义:</p>
 * <ol>
 *   <li>按新主键或旧 ID 定位接口, 停用返回 403, req_login=1 时强制 Sa-Token 登录(旧为 cmpp_user/cmpp_token Cookie);</li>
 *   <li>收集 query/form/JSON Body 参数注入脚本上下文(旧 pMap 含 request/response/POSTDATA/各参数);</li>
 *   <li>执行接口脚本(复用阶段7 Rhino 沙箱, 落 scr_script_exec_log);</li>
 *   <li>若配置 FreeMarker 输出模板则渲染 HTML, 否则返回 JSON 结果;</li>
 *   <li>无论成败落 open_api_call_log 调用审计(旧库无独立表, 商用增强)。</li>
 * </ol>
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenApiRuntimeService {

    private final OpenInterfaceService interfaceService;
    private final OpenApiCallLogService callLogService;
    private final ScriptExecService scriptExecService;
    /** 阶段14a: AppKey/HMAC 签名校验(商用增强, 默认 sign_required=0 跳过) */
    private final OpenSignService signService;
    /** 阶段14a: 字段适配器(保真旧 XAdapter) */
    private final FieldAdapterService fieldAdapterService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 自建 FreeMarker 配置(模板存库, StringReader 内联渲染, 与阶段8 PublishRenderService 一致) */
    private final Configuration freemarker = buildConfiguration();

    /** 运行时返回体(Controller 据此写 HttpServletResponse) */
    public static class RuntimeResult {
        public int statusCode = 200;
        public String contentType = "application/json;charset=UTF-8";
        public String body = "";
    }

    public RuntimeResult invoke(Long idOrOld, HttpServletRequest request, boolean debug) {
        long start = System.currentTimeMillis();
        RuntimeResult result = new RuntimeResult();
        OpenApiCallLog callLog = new OpenApiCallLog();
        callLog.setCallerIp(clientIp(request));
        callLog.setUserAgent(request.getHeader("User-Agent"));
        callLog.setRequestMethod(request.getMethod());
        callLog.setRequestUri(request.getRequestURI() + (request.getQueryString() == null ? "" : "?" + request.getQueryString()));

        // 原始请求体只读一次, 供签名 body 摘要与参数收集共用(application/json|text)
        String rawBody = readRawBody(request);
        OpenInterface iface = null;
        try {
            iface = interfaceService.findByIdOrOld(idOrOld);
            if (iface == null) {
                return finish(result, callLog, start, 404, "接口不存在或已删除: " + idOrOld, null);
            }
            callLog.setInterfaceId(iface.getId());
            callLog.setOldInterfaceId(iface.getOldId());
            callLog.setNodeId(iface.getNodeId());

            if (iface.getStatus() != null && iface.getStatus() == 0) {
                return finish(result, callLog, start, 403, "接口已停用: " + iface.getName(), iface);
            }

            // req_login=1: 强制登录(旧 RunTimeAuthorizationInterceptor 的现代化承接)
            Long callerUserId = null;
            String callerName = null;
            if (iface.getReqLogin() != null && iface.getReqLogin() == 1) {
                if (!StpUtil.isLogin()) {
                    return finish(result, callLog, start, 401, "该接口需要登录后调用(req_login=1)", iface);
                }
                callerUserId = StpUtil.getLoginIdAsLong();
                callerName = StpUtil.getLoginIdAsString();
                callLog.setCallerUserId(callerUserId);
                callLog.setCallerName(callerName);
            }

            // 阶段14a: sign_required=1 时强制 AppKey/HMAC 签名(旧系统无此机制, 属商用增强; 默认 0 跳过)
            OpenSignService.SignVerifyResult signResult = signService.verify(request, iface, rawBody);
            callLog.setSignResult(signResult.status);
            callLog.setAppKey(signResult.appKey);
            if (!signResult.ok()) {
                return finish(result, callLog, start, 401, "签名校验失败: " + signResult.reason, iface);
            }
            if (iface.getAdapterId() != null) {
                callLog.setAdapterId(iface.getAdapterId());
            }

            // 1. 收集请求参数(复用已读取的 rawBody)
            Map<String, Object> params = collectParams(request, rawBody);
            callLog.setRequestParams(abbreviate(objectMapper.writeValueAsString(params), 4000));

            // 2. 执行接口脚本(可选)
            String scriptStatus = "NONE";
            String scriptResult = "";
            String scriptStdout = "";
            String scriptError = null;
            if (StringUtils.hasText(iface.getScriptContent())) {
                ScriptExecDTO dto = new ScriptExecDTO();
                dto.setCode(iface.getScriptContent());
                dto.setParamsJson(objectMapper.writeValueAsString(params));
                dto.setTriggerType(debug ? "DEBUG" : "RUN");
                dto.setTimeoutMs(10000L);
                ScriptExecLog execLog = scriptExecService.execute(dto, callerUserId, callerName);
                scriptStatus = execLog.getStatus();
                scriptResult = execLog.getResultText() == null ? "" : execLog.getResultText();
                scriptStdout = execLog.getStdoutText() == null ? "" : execLog.getStdoutText();
                scriptError = execLog.getErrorMessage();
                if ("FAIL".equals(scriptStatus)) {
                    return finish(result, callLog, start, 500, "脚本运行时异常: " + scriptError, iface);
                }
            }

            // 阶段14a: 绑定字段适配器时, 对脚本返回的 JSON 数据做出参字段映射(内部->外部)
            if (iface.getAdapterId() != null && StringUtils.hasText(scriptResult)) {
                try {
                    Object parsed = objectMapper.readValue(scriptResult, Object.class);
                    Object adapted = fieldAdapterService.applyOutAdapter(iface.getAdapterId(), parsed);
                    scriptResult = objectMapper.writeValueAsString(adapted);
                } catch (Exception adaptEx) {
                    log.warn("[14a] 接口出参适配失败 interfaceId={}: {}", iface.getId(), adaptEx.getMessage());
                }
            }

            // 3. 模板渲染或 JSON 输出
            if (StringUtils.hasText(iface.getTemplateContent())) {
                Map<String, Object> model = new HashMap<>(params);
                model.put("scriptResult", scriptResult);
                model.put("scriptStdout", scriptStdout);
                model.put("scriptStatus", scriptStatus);
                model.put("scriptError", scriptError);
                model.put("interface", iface);
                Map<String, Object> env = new LinkedHashMap<>();
                env.put("ip", callLog.getCallerIp());
                env.put("method", request.getMethod());
                env.put("path", request.getRequestURI());
                env.put("query", request.getQueryString());
                env.put("userAgent", callLog.getUserAgent());
                env.put("time", LocalDateTime.now().toString());
                model.put("env", env);

                Template template = new Template("open-if-" + iface.getId(),
                        new StringReader(iface.getTemplateContent()), freemarker);
                StringWriter sw = new StringWriter();
                template.process(model, sw);
                result.statusCode = 200;
                result.contentType = "text/html;charset=UTF-8";
                result.body = sw.toString();
            } else {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("interfaceId", iface.getId());
                data.put("oldId", iface.getOldId());
                data.put("name", iface.getName());
                data.put("scriptStatus", scriptStatus);
                data.put("scriptResult", scriptResult);
                data.put("scriptStdout", scriptStdout);
                if (!StringUtils.hasText(scriptResult) && !StringUtils.hasText(iface.getScriptContent())) {
                    // 无脚本无模板: 返回接口元数据, 保证 1010 条迁移接口可被调用并得到可读响应
                    data.put("description", iface.getDescription());
                    data.put("params", iface.getParamsJson());
                    data.put("reqLogin", iface.getReqLogin());
                }
                result.statusCode = 200;
                result.contentType = "application/json;charset=UTF-8";
                result.body = objectMapper.writeValueAsString(Result.ok(data));
            }
            callLog.setStatus("SUCCESS");
            callLog.setResponseStatus(200);
        } catch (Exception e) {
            log.warn("[9b-3] 开放接口运行时异常 idOrOld={}: {}", idOrOld, e.getMessage(), e);
            return finish(result, callLog, start, 500, "接口运行异常: " + e.getMessage(), iface);
        } finally {
            callLog.setCostMs(System.currentTimeMillis() - start);
            if (callLog.getResponseStatus() == null) {
                callLog.setResponseStatus(result.statusCode);
            }
            if (callLog.getStatus() == null) {
                callLog.setStatus(result.statusCode == 200 ? "SUCCESS" : "FAIL");
            }
            callLogService.record(callLog);
        }
        return result;
    }

    /** 统一构造非 200 返回体(错误 JSON), 审计日志由 finally 落库 */
    private RuntimeResult finish(RuntimeResult result, OpenApiCallLog callLog, long start,
                                 int statusCode, String error, OpenInterface iface) {
        result.statusCode = statusCode;
        result.contentType = "application/json;charset=UTF-8";
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("code", statusCode);
        err.put("message", error);
        if (iface != null) {
            err.put("interfaceId", iface.getId());
            err.put("oldId", iface.getOldId());
        }
        try {
            result.body = objectMapper.writeValueAsString(err);
        } catch (Exception ignore) {
            result.body = "{\"code\":" + statusCode + ",\"message\":\"" + error + "\"}";
        }
        callLog.setResponseStatus(statusCode);
        callLog.setStatus("FAIL");
        callLog.setErrorMessage(abbreviate(error, 2000));
        return result;
    }

    /** 读取原始请求体(仅 json/text; form 表单由 getParameterMap 解析), 供签名摘要与参数收集共用 */
    private String readRawBody(HttpServletRequest request) {
        String ct = request.getContentType();
        if (ct == null || !(ct.contains("json") || ct.contains("text/"))) {
            return "";
        }
        try (BufferedReader br = request.getReader()) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            return sb.toString();
        } catch (Exception e) {
            log.warn("[14a] 读取请求体失败: {}", e.getMessage());
            return "";
        }
    }

    /** 收集 query/form 参数 + 已读取的 JSON/文本 Body(旧 InterfaceAction 读取 POSTDATA) */
    private Map<String, Object> collectParams(HttpServletRequest request, String rawBody) {
        Map<String, Object> params = new LinkedHashMap<>();
        Map<String, String[]> pm = request.getParameterMap();
        if (pm != null) {
            for (Map.Entry<String, String[]> e : pm.entrySet()) {
                String[] v = e.getValue();
                params.put(e.getKey(), (v != null && v.length > 0) ? v[0] : "");
            }
        }
        if (StringUtils.hasText(rawBody)) {
            params.put("POSTDATA", rawBody);
            params.put("body", rawBody);
        }
        return params;
    }

    private String clientIp(HttpServletRequest request) {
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

    private String abbreviate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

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
}
