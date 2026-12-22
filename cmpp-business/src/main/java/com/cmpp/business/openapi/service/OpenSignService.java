package com.cmpp.business.openapi.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.openapi.entity.OpenAppCredential;
import com.cmpp.business.openapi.entity.OpenInterface;
import com.cmpp.business.openapi.mapper.OpenAppCredentialMapper;
import com.cmpp.business.openapi.util.OpenSecretCipher;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 开放接口签名鉴权服务(阶段14a · 商用安全增强; 旧 CMPP 无此机制, 默认 sign_required=0 不启用)。
 *
 * <p>签名约定(调用方与服务端一致):</p>
 * <pre>
 *   X-App-Key:    凭证 appKey
 *   X-Timestamp:  毫秒或秒级时间戳(与服务端时差 ≤ 300 秒)
 *   X-Nonce:      一次性随机串(5 分钟内不可重复, 防重放)
 *   X-Sign:       HMAC-SHA256(appSecret, stringToSign) 的十六进制小写
 *   stringToSign = HTTP_METHOD + "\n" + requestURI + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(rawBody)
 * </pre>
 * <p>GET 请求 rawBody 为空串; requestURI 不含 query string(查询参数由调用方自行纳入 body/签名或仅靠 HTTPS 保护)。</p>
 *
 * <p>防重放 nonce 目前为单体内存缓存(与 Sa-Token 内存 DAO 同一边界), 生产多实例请切 Redis(阶段10/#40)。</p>
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenSignService {

    private final OpenAppCredentialMapper credentialMapper;
    private final OpenSecretCipher secretCipher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 时间窗 ±5 分钟 */
    private static final long WINDOW_MS = 5 * 60 * 1000L;
    /** nonce 缓存过期时间(略大于时间窗) */
    private static final long NONCE_TTL_MS = 6 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** nonce -> 过期时间戳; 单体内存防重放, 生产切 Redis */
    private final Map<String, Long> nonceCache = new ConcurrentHashMap<>();

    /** 签发凭证: 生成 appKey/appSecret, 库内存密文, 明文仅本次返回 */
    public OpenAppCredential issue(Long nodeId, String appName, List<Long> allowedInterfaceIds,
                                   Integer expireDays, String remark) {
        String appKey = "cmpp_" + randomHex(8);
        String appSecret = randomHex(16);
        OpenAppCredential c = new OpenAppCredential();
        c.setNodeId(nodeId);
        c.setAppKey(appKey);
        c.setAppSecretCipher(secretCipher.encrypt(appSecret));
        c.setAppName(appName);
        c.setStatus(1);
        if (expireDays != null && expireDays > 0) {
            c.setExpireTime(LocalDateTime.now().plusDays(expireDays));
        }
        if (allowedInterfaceIds != null && !allowedInterfaceIds.isEmpty()) {
            try {
                c.setAllowedInterfaceIds(objectMapper.writeValueAsString(allowedInterfaceIds));
            } catch (Exception e) {
                throw new IllegalArgumentException("允许接口列表序列化失败", e);
            }
        }
        c.setRemark(remark);
        credentialMapper.insert(c);
        c.setAppSecret(appSecret);
        return c;
    }

    /** 重置密钥: 旧 secret 立即失效, 返回新明文(仅一次) */
    public OpenAppCredential resetSecret(Long id) {
        OpenAppCredential c = credentialMapper.selectById(id);
        if (c == null) {
            throw new IllegalArgumentException("凭证不存在: " + id);
        }
        String appSecret = randomHex(16);
        c.setAppSecretCipher(secretCipher.encrypt(appSecret));
        credentialMapper.updateById(c);
        c.setAppSecret(appSecret);
        return c;
    }

    public OpenAppCredential getByAppKey(String appKey) {
        if (!StringUtils.hasText(appKey)) {
            return null;
        }
        return credentialMapper.selectOne(new LambdaQueryWrapper<OpenAppCredential>()
                .eq(OpenAppCredential::getAppKey, appKey).last("limit 1"));
    }

    /**
     * 校验请求签名。
     *
     * @param iface   目标接口定义(signRequired=0 时直接 SKIP 放行, 保留旧匿名/登录链路)
     * @param rawBody 原始请求体(GET 为空串), 用于 body 摘要
     */
    public SignVerifyResult verify(HttpServletRequest request, OpenInterface iface, String rawBody) {
        if (iface == null || iface.getSignRequired() == null || iface.getSignRequired() != 1) {
            return SignVerifyResult.skip();
        }
        String appKey = request.getHeader("X-App-Key");
        String timestamp = request.getHeader("X-Timestamp");
        String nonce = request.getHeader("X-Nonce");
        String sign = request.getHeader("X-Sign");
        if (!StringUtils.hasText(appKey) || !StringUtils.hasText(timestamp)
                || !StringUtils.hasText(nonce) || !StringUtils.hasText(sign)) {
            return SignVerifyResult.fail(appKey, "缺少签名头(X-App-Key/X-Timestamp/X-Nonce/X-Sign)");
        }

        // 1) 时间窗(兼容秒/毫秒)
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
            if (ts < 10_000_000_000L) {
                ts *= 1000L;
            }
        } catch (NumberFormatException e) {
            return SignVerifyResult.fail(appKey, "X-Timestamp 不是合法时间戳");
        }
        long now = System.currentTimeMillis();
        if (Math.abs(now - ts) > WINDOW_MS) {
            return SignVerifyResult.fail(appKey, "请求时间戳超出 ±5 分钟有效窗口");
        }

        // 2) nonce 防重放(签名通过前先查, 命中即拒)
        String nonceKey = appKey + ":" + nonce;
        purgeExpiredNonce(now);
        if (nonceCache.containsKey(nonceKey)) {
            return SignVerifyResult.fail(appKey, "nonce 重复, 疑似重放请求");
        }

        // 3) 凭证存在/启用/未过期
        OpenAppCredential credential = getByAppKey(appKey);
        if (credential == null) {
            return SignVerifyResult.fail(appKey, "AppKey 不存在");
        }
        if (credential.getStatus() == null || credential.getStatus() != 1) {
            return SignVerifyResult.fail(appKey, "凭证已停用");
        }
        if (credential.getExpireTime() != null && credential.getExpireTime().isBefore(LocalDateTime.now())) {
            return SignVerifyResult.fail(appKey, "凭证已过期");
        }

        // 4) 允许调用的接口范围
        if (StringUtils.hasText(credential.getAllowedInterfaceIds())) {
            try {
                List<Long> allowed = objectMapper.readValue(credential.getAllowedInterfaceIds(),
                        objectMapper.getTypeFactory().constructCollectionType(List.class, Long.class));
                if (allowed != null && !allowed.isEmpty()
                        && (iface.getId() == null || !allowed.contains(iface.getId()))) {
                    return SignVerifyResult.fail(appKey, "该凭证无权调用此接口");
                }
            } catch (Exception e) {
                log.warn("[14a] 凭证 allowedInterfaceIds 解析失败 appKey={}: {}", appKey, e.getMessage());
                return SignVerifyResult.fail(appKey, "凭证授权范围配置非法");
            }
        }

        // 5) 重算签名并常量时间比较
        String body = rawBody == null ? "" : rawBody;
        String bodySha = sha256Hex(body);
        String stringToSign = request.getMethod().toUpperCase() + "\n"
                + request.getRequestURI() + "\n"
                + timestamp.trim() + "\n"
                + nonce.trim() + "\n"
                + bodySha;
        String expected;
        try {
            expected = hmacSha256Hex(secretCipher.decrypt(credential.getAppSecretCipher()), stringToSign);
        } catch (Exception e) {
            log.warn("[14a] 凭证密钥解密失败 appKey={}: {}", appKey, e.getMessage());
            return SignVerifyResult.fail(appKey, "服务端凭证密钥异常");
        }
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sign.trim().toLowerCase().getBytes(StandardCharsets.UTF_8))) {
            return SignVerifyResult.fail(appKey, "签名校验失败");
        }

        // 6) 通过后登记 nonce
        nonceCache.put(nonceKey, now + NONCE_TTL_MS);
        return SignVerifyResult.pass(appKey, credential);
    }

    private void purgeExpiredNonce(long now) {
        if (nonceCache.size() < 2048) {
            return;
        }
        nonceCache.entrySet().removeIf(e -> e.getValue() < now);
    }

    private static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public static String hmacSha256Hex(String secret, String data) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 不可用", e);
        }
    }

    /** 校验结果: status=PASS/FAIL/SKIP; ok() 为 true 表示放行(SKIP 与 PASS 均放行) */
    public static class SignVerifyResult {
        public final String status;
        public final String appKey;
        public final String reason;
        public final OpenAppCredential credential;

        private SignVerifyResult(String status, String appKey, String reason, OpenAppCredential credential) {
            this.status = status;
            this.appKey = appKey;
            this.reason = reason;
            this.credential = credential;
        }

        public static SignVerifyResult pass(String appKey, OpenAppCredential c) {
            return new SignVerifyResult("PASS", appKey, null, c);
        }

        public static SignVerifyResult fail(String appKey, String reason) {
            return new SignVerifyResult("FAIL", appKey, reason, null);
        }

        public static SignVerifyResult skip() {
            return new SignVerifyResult("SKIP", null, null, null);
        }

        public boolean ok() {
            return !"FAIL".equals(status);
        }
    }
}
