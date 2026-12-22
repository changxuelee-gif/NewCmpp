package com.cmpp.business.runtimecompat.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.runtimecompat.dto.ProxyResult;
import com.cmpp.business.runtimecompat.entity.ProxyCallLog;
import com.cmpp.business.runtimecompat.entity.ProxyConfig;
import com.cmpp.business.runtimecompat.mapper.ProxyCallLogMapper;
import com.cmpp.business.runtimecompat.mapper.ProxyConfigMapper;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 旧 ProxyAction 安全重建服务(阶段14b)。
 *
 * <p>旧 {@code /runtime/proxy.jhtml} 无鉴权、无白名单、服务端直接发起 HTTP 请求(SSRF 面),
 * 提供 execute(GET 透传 query)/sendGet(params JSON)/sendPost(表单)/image(二进制) 四个动作。</p>
 *
 * <p>新系统保留参数形态与"服务端代取内容"的操作语义, 但默认关闭并强制安全加固:</p>
 * <ul>
 *   <li>节点级配置 runtime_proxy_config, enabled=1 才放行; node_id=0 为全局默认;</li>
 *   <li>仅 http/https; host 白名单(精确/后缀/通配/端口); 方法白名单;</li>
 *   <li>DNS 解析后拒绝环回/内网/链路本地(含云元数据 169.254.169.254)/组播, 防 SSRF;</li>
 *   <li>连接/读取超时、响应体大小上限、重定向手动校验(默认不跟随);</li>
 *   <li>不转发调用方 Cookie/Authorization; 每次调用落 runtime_proxy_call_log 审计。</li>
 * </ul>
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProxyCompatService {

    private final ProxyConfigMapper configMapper;
    private final ProxyCallLogMapper callLogMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final int MAX_REDIRECT = 3;
    private static final int PREVIEW_LEN = 500;

    // ============================ 管理端 CRUD ============================

    public PageResult<ProxyConfig> page(long pageNum, long pageSize, Long nodeId, String keyword) {
        LambdaQueryWrapper<ProxyConfig> w = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            w.eq(ProxyConfig::getNodeId, nodeId);
        }
        if (keyword != null && !keyword.isBlank()) {
            w.like(ProxyConfig::getConfigName, keyword.trim());
        }
        w.orderByDesc(ProxyConfig::getId);
        return PageResult.of(configMapper.selectPage(new Page<>(pageNum, pageSize), w));
    }

    public ProxyConfig detail(Long id) {
        ProxyConfig cfg = configMapper.selectById(id);
        if (cfg == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "代理配置不存在: " + id);
        }
        return cfg;
    }

    public Long create(ProxyConfig body) {
        validateHostsJson(body.getAllowedHosts());
        ProxyConfig cfg = new ProxyConfig();
        applyDefaults(cfg);
        cfg.setNodeId(body.getNodeId() == null ? 0L : body.getNodeId());
        cfg.setConfigName(body.getConfigName());
        cfg.setEnabled(body.getEnabled() == null ? 0 : body.getEnabled());
        cfg.setAllowedHosts(body.getAllowedHosts());
        cfg.setAllowedMethods(body.getAllowedMethods());
        cfg.setConnectTimeoutMs(body.getConnectTimeoutMs());
        cfg.setReadTimeoutMs(body.getReadTimeoutMs());
        cfg.setMaxBytes(body.getMaxBytes());
        cfg.setFollowRedirects(body.getFollowRedirects());
        cfg.setAllowPrivateNetwork(body.getAllowPrivateNetwork());
        cfg.setAllowAnonymous(body.getAllowAnonymous());
        cfg.setRemark(body.getRemark());
        configMapper.insert(cfg);
        return cfg.getId();
    }

    public void update(Long id, ProxyConfig body) {
        ProxyConfig exist = detail(id);
        if (body.getAllowedHosts() != null) {
            validateHostsJson(body.getAllowedHosts());
            exist.setAllowedHosts(body.getAllowedHosts());
        }
        if (body.getConfigName() != null) {
            exist.setConfigName(body.getConfigName());
        }
        if (body.getEnabled() != null) {
            exist.setEnabled(body.getEnabled());
        }
        if (body.getAllowedMethods() != null) {
            exist.setAllowedMethods(body.getAllowedMethods());
        }
        if (body.getConnectTimeoutMs() != null) {
            exist.setConnectTimeoutMs(body.getConnectTimeoutMs());
        }
        if (body.getReadTimeoutMs() != null) {
            exist.setReadTimeoutMs(body.getReadTimeoutMs());
        }
        if (body.getMaxBytes() != null) {
            exist.setMaxBytes(body.getMaxBytes());
        }
        if (body.getFollowRedirects() != null) {
            exist.setFollowRedirects(body.getFollowRedirects());
        }
        if (body.getAllowPrivateNetwork() != null) {
            exist.setAllowPrivateNetwork(body.getAllowPrivateNetwork());
        }
        if (body.getAllowAnonymous() != null) {
            exist.setAllowAnonymous(body.getAllowAnonymous());
        }
        if (body.getRemark() != null) {
            exist.setRemark(body.getRemark());
        }
        configMapper.updateById(exist);
    }

    public void delete(Long id) {
        detail(id);
        configMapper.deleteById(id);
    }

    /** 管理端在线测试(复用运行时转发, 审计 clientIp=test) */
    public ProxyResult test(Long id, String url, String method) {
        ProxyConfig cfg = detail(id);
        return forward(cfg.getNodeId(), url, method, null, null, "test");
    }

    /** 代理调用审计分页(只追加表, 按时间倒序) */
    public PageResult<ProxyCallLog> callLogPage(long pageNum, long pageSize, Long nodeId, String result) {
        LambdaQueryWrapper<ProxyCallLog> w = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            w.eq(ProxyCallLog::getNodeId, nodeId);
        }
        if (result != null && !result.isBlank()) {
            w.eq(ProxyCallLog::getResult, result.trim().toUpperCase());
        }
        w.orderByDesc(ProxyCallLog::getId);
        return PageResult.of(callLogMapper.selectPage(new Page<>(pageNum, pageSize), w));
    }

    // ============================ 运行时转发 ============================

    /** 按节点解析配置: 节点级优先, 否则全局 node_id=0, 再否则默认关闭 */
    public ProxyConfig getConfig(Long nodeId) {
        ProxyConfig cfg = null;
        if (nodeId != null) {
            cfg = configMapper.selectOne(new LambdaQueryWrapper<ProxyConfig>()
                    .eq(ProxyConfig::getNodeId, nodeId).last("LIMIT 1"));
        }
        if (cfg == null) {
            cfg = configMapper.selectOne(new LambdaQueryWrapper<ProxyConfig>()
                    .eq(ProxyConfig::getNodeId, 0L).last("LIMIT 1"));
        }
        if (cfg == null) {
            cfg = defaultConfig();
        }
        return cfg;
    }

    /**
     * 统一转发入口。
     *
     * @param nodeId     节点(旧 proxy 无节点, 传 null 走全局配置)
     * @param url        目标 URL
     * @param method     GET/POST
     * @param params     原始请求参数(含 url, 内部剔除), 可为 null
     * @param paramsJson sendGet 的 params JSON 字符串, 可为 null
     * @param clientIp   调用方 IP(审计)
     */
    public ProxyResult forward(Long nodeId, String url, String method,
                                Map<String, String[]> params, String paramsJson, String clientIp) {
        long start = System.currentTimeMillis();
        ProxyConfig cfg = getConfig(nodeId);
        ProxyResult result = new ProxyResult();
        result.setResult("FAIL");
        String host = null;
        try {
            method = method == null ? "GET" : method.trim().toUpperCase();
            if (url == null || url.isBlank()) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "url 不能为空");
            }
            URI uri = URI.create(url.trim());
            if (uri.getScheme() == null || (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme()))) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "仅允许 http/https 协议");
            }
            host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "目标 URL 缺少 host");
            }

            // 1) 开关
            if (cfg.getEnabled() == null || cfg.getEnabled() != 1) {
                result.setResult("BLOCK");
                result.setBlockedReason("代理未启用: 请在「开放接口-代理配置」中开启并配置 host 白名单");
                return result;
            }
            // 2) 方法白名单
            List<String> allowedMethods = splitCsv(cfg.getAllowedMethods());
            if (!allowedMethods.contains(method)) {
                result.setResult("BLOCK");
                result.setBlockedReason("方法 " + method + " 不在允许列表: " + allowedMethods);
                return result;
            }
            // 3) host 白名单
            List<String> allowedHosts = parseHosts(cfg.getAllowedHosts());
            int port = uri.getPort() == -1 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
            if (!matchesHost(allowedHosts, host, port)) {
                result.setResult("BLOCK");
                result.setBlockedReason("目标 host 不在白名单: " + host);
                return result;
            }
            // 4) 内网/环回拦截(allowPrivateNetwork=1 仅本地联调)
            if (cfg.getAllowPrivateNetwork() == null || cfg.getAllowPrivateNetwork() != 1) {
                if (isPrivateAddress(host)) {
                    result.setResult("BLOCK");
                    result.setBlockedReason("禁止访问内网/环回/链路本地地址: " + host);
                    return result;
                }
            }

            // 5) 合并参数(剔除 url)
            Map<String, String> merged = mergeParams(params, paramsJson);
            String query = buildQuery(merged);
            String finalUrl = url.trim();
            if ("GET".equals(method) && !merged.isEmpty()) {
                finalUrl = appendQuery(finalUrl, query);
            }

            // 6) 执行(含手动重定向校验)
            byte[] body = null;
            String contentType = "application/octet-stream";
            int statusCode = 0;
            String currentUrl = finalUrl;
            int redirects = 0;
            while (true) {
                HttpRequest.Builder rb = HttpRequest.newBuilder()
                        .uri(URI.create(currentUrl))
                        .timeout(Duration.ofMillis(cfg.getReadTimeoutMs() == null ? 10000 : cfg.getReadTimeoutMs()))
                        .header("User-Agent", "CMPP-Proxy/14b");
                if ("POST".equals(method)) {
                    rb.header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                            .POST(HttpRequest.BodyPublishers.ofString(query, StandardCharsets.UTF_8));
                } else {
                    rb.GET();
                }
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(cfg.getConnectTimeoutMs() == null ? 5000 : cfg.getConnectTimeoutMs()))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
                HttpResponse<InputStream> resp = client.send(rb.build(), HttpResponse.BodyHandlers.ofInputStream());
                statusCode = resp.statusCode();
                contentType = resp.headers().firstValue("content-type").orElse("application/octet-stream");
                InputStream is = resp.body();
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                long total = 0;
                boolean over = false;
                int maxBytes = cfg.getMaxBytes() == null ? 2 * 1024 * 1024 : cfg.getMaxBytes();
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > maxBytes) {
                        over = true;
                        break;
                    }
                    bos.write(buf, 0, n);
                }
                is.close();
                if (over) {
                    result.setResult("FAIL");
                    result.setStatusCode(413);
                    result.setBlockedReason("响应体超过 maxBytes=" + maxBytes + " 字节, 已中止");
                    result.setTruncated(true);
                    return result;
                }
                body = bos.toByteArray();

                // 手动重定向(默认不跟随; 开启后每次重新校验白名单与内网)
                if (cfg.getFollowRedirects() != null && cfg.getFollowRedirects() == 1
                        && statusCode >= 300 && statusCode < 400 && redirects < MAX_REDIRECT) {
                    String location = resp.headers().firstValue("location").orElse(null);
                    if (location != null && !location.isBlank()) {
                        URI base = URI.create(currentUrl);
                        URI next = base.resolve(location);
                        if (next.getScheme() == null || (!"http".equalsIgnoreCase(next.getScheme()) && !"https".equalsIgnoreCase(next.getScheme()))) {
                            break;
                        }
                        String nextHost = next.getHost();
                        int nextPort = next.getPort() == -1 ? ("https".equalsIgnoreCase(next.getScheme()) ? 443 : 80) : next.getPort();
                        if (!matchesHost(allowedHosts, nextHost, nextPort)
                                || ((cfg.getAllowPrivateNetwork() == null || cfg.getAllowPrivateNetwork() != 1) && isPrivateAddress(nextHost))) {
                            result.setResult("BLOCK");
                            result.setBlockedReason("重定向目标未通过安全校验: " + nextHost);
                            return result;
                        }
                        currentUrl = next.toString();
                        redirects++;
                        continue;
                    }
                }
                break;
            }

            result.setResult("PASS");
            result.setStatusCode(statusCode);
            result.setContentType(contentType);
            result.setBody(body);
            result.setBytes(body == null ? 0 : body.length);
            result.setFinalUrl(currentUrl);
            result.setBodyPreview(preview(body, contentType));
            return result;
        } catch (BusinessException be) {
            result.setResult("BLOCK");
            result.setBlockedReason(be.getMessage());
            return result;
        } catch (Exception e) {
            log.warn("[阶段14b] 代理转发失败 url={}: {}", url, e.getMessage());
            result.setResult("FAIL");
            result.setBlockedReason("代理请求异常: " + e.getMessage());
            return result;
        } finally {
            result.setCostMs(System.currentTimeMillis() - start);
            audit(nodeId, clientIp, method, url, host, result);
        }
    }

    // ============================ 安全工具 ============================

    private boolean isPrivateAddress(String host) {
        try {
            InetAddress[] addrs = InetAddress.getAllByName(host);
            for (InetAddress a : addrs) {
                if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress()
                        || a.isSiteLocalAddress() || a.isMulticastAddress()) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            // DNS 解析失败按内网/不可达处理, 拒绝放行
            return true;
        }
    }

    private boolean matchesHost(List<String> allowedHosts, String host, int port) {
        if (allowedHosts == null || allowedHosts.isEmpty() || host == null) {
            return false;
        }
        String h = host.toLowerCase();
        for (String entry : allowedHosts) {
            String e = entry.trim().toLowerCase();
            if (e.isEmpty()) {
                continue;
            }
            String hostPart = e;
            Integer entryPort = null;
            int colon = e.lastIndexOf(':');
            if (colon > 0 && e.indexOf(':') == colon) {
                // 仅一个冒号且其后为数字 → host:port(IPv6 场景不在此处理)
                String portPart = e.substring(colon + 1);
                if (portPart.matches("\\d+")) {
                    hostPart = e.substring(0, colon);
                    entryPort = Integer.parseInt(portPart);
                }
            }
            if (entryPort != null && entryPort != port) {
                continue;
            }
            if ("*".equals(hostPart) || "*.*".equals(hostPart)) {
                return true;
            }
            if (hostPart.startsWith("*.")) {
                String suffix = hostPart.substring(2);
                if (h.equals(suffix) || h.endsWith("." + suffix)) {
                    return true;
                }
            } else if (hostPart.startsWith(".")) {
                String suffix = hostPart.substring(1);
                if (h.equals(suffix) || h.endsWith("." + suffix)) {
                    return true;
                }
            } else if (h.equals(hostPart)) {
                return true;
            }
        }
        return false;
    }

    private List<String> parseHosts(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<String> list = objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
            return list == null ? new ArrayList<>() : list;
        } catch (Exception e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "allowedHosts 不是合法 JSON 数组: " + e.getMessage());
        }
    }

    private void validateHostsJson(String json) {
        if (json == null || json.isBlank()) {
            return;
        }
        parseHosts(json);
    }

    private List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return new ArrayList<>();
        }
        List<String> r = new ArrayList<>();
        for (String s : csv.split(",")) {
            if (!s.trim().isEmpty()) {
                r.add(s.trim().toUpperCase());
            }
        }
        return r;
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> mergeParams(Map<String, String[]> params, String paramsJson) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (params != null) {
            for (Map.Entry<String, String[]> e : params.entrySet()) {
                if ("url".equalsIgnoreCase(e.getKey()) || e.getValue() == null || e.getValue().length == 0) {
                    continue;
                }
                merged.put(e.getKey(), e.getValue()[0]);
            }
        }
        if (paramsJson != null && !paramsJson.isBlank()) {
            try {
                Map<String, Object> j = objectMapper.readValue(paramsJson, Map.class);
                if (j != null) {
                    for (Map.Entry<String, Object> e : j.entrySet()) {
                        if (!"url".equalsIgnoreCase(e.getKey()) && e.getValue() != null) {
                            merged.put(e.getKey(), String.valueOf(e.getValue()));
                        }
                    }
                }
            } catch (Exception e) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "params 不是合法 JSON: " + e.getMessage());
            }
        }
        return merged;
    }

    private String buildQuery(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(java.net.URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8));
            sb.append('=');
            sb.append(java.net.URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private String appendQuery(String url, String query) {
        if (query == null || query.isEmpty()) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + query;
    }

    private String preview(byte[] body, String contentType) {
        if (body == null) {
            return null;
        }
        boolean text = contentType != null && (contentType.contains("text") || contentType.contains("json")
                || contentType.contains("xml") || contentType.contains("javascript") || contentType.contains("html"));
        if (!text) {
            return "[二进制响应 " + body.length + " 字节, 类型 " + contentType + "]";
        }
        String s = new String(body, StandardCharsets.UTF_8);
        return s.length() <= PREVIEW_LEN ? s : s.substring(0, PREVIEW_LEN) + "...(截断)";
    }

    private ProxyConfig defaultConfig() {
        ProxyConfig c = new ProxyConfig();
        c.setId(0L);
        c.setNodeId(0L);
        c.setConfigName("默认(未配置, 代理关闭)");
        c.setEnabled(0);
        c.setAllowedHosts("[]");
        c.setAllowedMethods("GET,POST");
        c.setConnectTimeoutMs(5000);
        c.setReadTimeoutMs(10000);
        c.setMaxBytes(2 * 1024 * 1024);
        c.setFollowRedirects(0);
        c.setAllowPrivateNetwork(0);
        c.setAllowAnonymous(0);
        return c;
    }

    private void applyDefaults(ProxyConfig cfg) {
        if (cfg.getAllowedMethods() == null || cfg.getAllowedMethods().isBlank()) {
            cfg.setAllowedMethods("GET,POST");
        }
        if (cfg.getConnectTimeoutMs() == null) {
            cfg.setConnectTimeoutMs(5000);
        }
        if (cfg.getReadTimeoutMs() == null) {
            cfg.setReadTimeoutMs(10000);
        }
        if (cfg.getMaxBytes() == null) {
            cfg.setMaxBytes(2 * 1024 * 1024);
        }
        if (cfg.getFollowRedirects() == null) {
            cfg.setFollowRedirects(0);
        }
        if (cfg.getAllowPrivateNetwork() == null) {
            cfg.setAllowPrivateNetwork(0);
        }
        if (cfg.getAllowAnonymous() == null) {
            cfg.setAllowAnonymous(0);
        }
    }

    private void audit(Long nodeId, String clientIp, String method, String url, String host, ProxyResult r) {
        try {
            ProxyCallLog log = new ProxyCallLog();
            log.setId(IdWorker.getId());
            log.setNodeId(nodeId);
            log.setClientIp(clientIp);
            log.setMethod(method);
            log.setTargetUrl(url != null && url.length() > 1000 ? url.substring(0, 1000) : url);
            log.setHost(host);
            log.setStatusCode(r.getStatusCode());
            log.setResponseBytes(r.getBytes());
            log.setCostMs(r.getCostMs());
            log.setResult(r.getResult());
            log.setErrorMsg(r.getBlockedReason() != null && r.getBlockedReason().length() > 1000
                    ? r.getBlockedReason().substring(0, 1000) : r.getBlockedReason());
            log.setCreateTime(LocalDateTime.now());
            callLogMapper.insert(log);
        } catch (Exception e) {
            log.warn("[阶段14b] 代理审计写入失败: {}", e.getMessage());
        }
    }
}
