package com.cmpp.business.openapi.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 开放接口 AppSecret 可逆加密器(阶段14a 签名增强)。
 * <p>签名校验需要用明文 secret 重算 HMAC, 因此不能用 BCrypt 单向哈希; 这里采用 AES/GCM/NoPadding
 * (12 字节随机 IV + 128bit Tag), 密文格式 Base64(IV || 密文+Tag)。密钥由配置
 * {@code cmpp.openapi.secret-key} 经 SHA-256 派生, 生产环境必须通过环境变量/配置中心覆盖默认值。</p>
 *
 * @author licx
 */
@Component
public class OpenSecretCipher {

    private static final String TRANSFORM = "AES/GCM/NoPadding";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec keySpec;
    private final SecureRandom random = new SecureRandom();

    public OpenSecretCipher(@Value("${cmpp.openapi.secret-key:cmpp-openapi-default-secret-key-2026-licx}") String secretKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(secretKey.getBytes(StandardCharsets.UTF_8));
            this.keySpec = new SecretKeySpec(digest, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("初始化 OpenSecretCipher 失败", e);
        }
    }

    /** 加密明文, 返回 Base64(IV || ciphertext+tag) */
    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORM);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("AppSecret 加密失败", e);
        }
    }

    /** 解密 {@link #encrypt} 产出的 Base64 密文 */
    public String decrypt(String cipherBase64) {
        try {
            byte[] all = Base64.getDecoder().decode(cipherBase64);
            byte[] iv = new byte[IV_LEN];
            System.arraycopy(all, 0, iv, 0, IV_LEN);
            byte[] ct = new byte[all.length - IV_LEN];
            System.arraycopy(all, IV_LEN, ct, 0, ct.length);
            Cipher cipher = Cipher.getInstance(TRANSFORM);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("AppSecret 解密失败", e);
        }
    }
}
