package com.cmpp.auth.service;

import cn.hutool.core.util.StrUtil;
import com.cmpp.auth.dto.CaptchaVO;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.Random;
import java.util.UUID;

/**
 * 图形验证码服务
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 生成 4 位字符图片, 答案以小写存入 Redis(5 分钟), 登录校验后立即删除(一次性)。
 * 可通过 cmpp.captcha.enabled=false 关闭(仅建议本地联调)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    private final RedisTemplate<String, Object> redisTemplate;

    @Value("${cmpp.captcha.enabled:true}")
    private boolean enabled;

    /** 去除易混字符 0/O/1/I/L */
    private static final String CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LEN = 4;
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;

    /** 生成验证码 */
    public CaptchaVO generate() {
        String key = UUID.randomUUID().toString().replace("-", "");
        String code = randomCode(CODE_LEN);
        redisTemplate.opsForValue().set(
                CommonConstants.CAPTCHA_REDIS_PREFIX + key,
                code.toLowerCase(),
                Duration.ofSeconds(CommonConstants.CAPTCHA_EXPIRE_SECONDS));
        String base64 = drawImage(code);
        return new CaptchaVO(key, "data:image/png;base64," + base64);
    }

    /** 校验验证码(一次性, 无论对错都删除) */
    public boolean validate(String key, String input) {
        if (!enabled) {
            return true;
        }
        if (StrUtil.isBlank(key) || StrUtil.isBlank(input)) {
            return false;
        }
        String redisKey = CommonConstants.CAPTCHA_REDIS_PREFIX + key;
        Object cached = redisTemplate.opsForValue().get(redisKey);
        redisTemplate.delete(redisKey);
        return cached != null && cached.toString().equalsIgnoreCase(input.trim());
    }

    private String randomCode(int len) {
        Random random = new Random();
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(CHARS.charAt(random.nextInt(CHARS.length())));
        }
        return sb.toString();
    }

    /** 绘制带干扰线的验证码图片并转 Base64 */
    private String drawImage(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        Random random = new Random();
        // 背景
        g.setColor(new Color(245, 247, 250));
        g.fillRect(0, 0, WIDTH, HEIGHT);
        // 干扰线
        for (int i = 0; i < 6; i++) {
            g.setColor(new Color(180 + random.nextInt(60), 180 + random.nextInt(60), 200 + random.nextInt(55)));
            g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT),
                    random.nextInt(WIDTH), random.nextInt(HEIGHT));
        }
        // 字符
        g.setFont(new Font("Arial", Font.BOLD, 26));
        for (int i = 0; i < code.length(); i++) {
            g.setColor(new Color(30 + random.nextInt(120), 60 + random.nextInt(120), 120 + random.nextInt(100)));
            g.drawString(String.valueOf(code.charAt(i)), 14 + i * 25, 29);
        }
        g.dispose();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            log.error("验证码图片生成失败", e);
            throw new BusinessException("验证码生成失败");
        }
    }
}
