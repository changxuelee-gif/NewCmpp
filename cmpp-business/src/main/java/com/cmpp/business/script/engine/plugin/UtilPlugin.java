package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 通用工具插件(阶段7)。JS 中以 {@code util.xxx()} 调用, 对应旧 UtilPlugin/MD5。
 *
 * @author licx
 */
@Component
public class UtilPlugin implements ScriptPlugin {

    public String uuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public long now() {
        return System.currentTimeMillis();
    }

    public String nowText() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    public int randomInt(int min, int max) {
        if (max <= min) {
            return min;
        }
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    public String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 计算失败: " + e.getMessage(), e);
        }
    }

    public long parseLong(String s, long defaultValue) {
        try {
            return s == null || s.isBlank() ? defaultValue : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public int parseInt(String s, int defaultValue) {
        try {
            return s == null || s.isBlank() ? defaultValue : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public String timestampToText(long epochMilli) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli), ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    @Override
    public String code() {
        return "util";
    }

    @Override
    public String name() {
        return "通用工具插件";
    }

    @Override
    public String category() {
        return "工具";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "UUID/时间戳/随机数/MD5/数值解析等通用工具。";
    }
}
