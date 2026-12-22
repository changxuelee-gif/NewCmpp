package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.CRC32;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 编解码插件(阶段18c-2)。JS 中以 {@code coder.xxx()} 调用。
 * <p>开发者: licx 2026-12。对齐老系统 {@code com.ifeng.cmpp.script.plugin.CoderPlugin} 的常用方法:
 * md5Encode / urlEncode / urlDecode / base64Encode / base64Decode / SHA1 / hmac_sha1 / crc32Encode / escape。</p>
 *
 * <p>安全分级: <b>零依赖纯 JDK 计算</b>, 不触网、不读文件、不执行命令, 可在沙箱内安全开放。
 * 与老系统差异(实现层等价修正):</p>
 * <ul>
 *   <li>老 {@code crc32Encode} 内部固定拼接盐值 "I love Ifeng"(历史特定), 新系统改为标准 CRC32 无盐,
 *       避免隐式盐导致结果不可预期; 如需老口径可在脚本内自行拼接后再调用。</li>
 *   <li>老 {@code base64Decode(str,code)} 的 code 为空串判断用 {@code ==""}(引用比较, 恒 false),
 *       新系统统一空值回退 UTF-8。</li>
 *   <li>新增 sha256, 满足现代签名/摘要需求。</li>
 * </ul>
 *
 * @author licx
 */
@Component
public class CoderPlugin implements ScriptPlugin {

    /** MD5 摘要, 返回 32 位大写 Hex(对齐老 md5Encode) */
    public String md5Encode(String plainText) {
        return digest("MD5", plainText, true);
    }

    /** SHA-1 摘要, 返回 40 位小写 Hex(对齐老 SHA1) */
    public String sha1(String value) {
        return digest("SHA-1", value, false);
    }

    /** SHA-256 摘要, 返回 64 位小写 Hex */
    public String sha256(String value) {
        return digest("SHA-256", value, false);
    }

    /** Base64 编码(UTF-8) */
    public String base64Encode(String str) {
        if (str == null) {
            return "";
        }
        return java.util.Base64.getEncoder().encodeToString(str.getBytes(StandardCharsets.UTF_8));
    }

    /** Base64 解码为 UTF-8 文本(非法输入抛 IllegalArgumentException, 由执行器回传脚本) */
    public String base64Decode(String str) {
        if (str == null) {
            return "";
        }
        byte[] raw = java.util.Base64.getDecoder().decode(str.trim());
        return new String(raw, StandardCharsets.UTF_8);
    }

    /** URL 编码, charset 为空默认 UTF-8(对齐老 urlEncode) */
    public String urlEncode(String url, String charset) {
        try {
            return URLEncoder.encode(url == null ? "" : url, charset == null || charset.isBlank() ? "UTF-8" : charset);
        } catch (Exception e) {
            throw new IllegalArgumentException("urlEncode 失败: " + e.getMessage(), e);
        }
    }

    /** URL 解码, charset 为空默认 UTF-8(对齐老 urlDecode) */
    public String urlDecode(String url, String charset) {
        try {
            return URLDecoder.decode(url == null ? "" : url, charset == null || charset.isBlank() ? "UTF-8" : charset);
        } catch (Exception e) {
            throw new IllegalArgumentException("urlDecode 失败: " + e.getMessage(), e);
        }
    }

    /** HMAC-SHA1 签名, 返回小写 Hex(对齐老 hmac_sha1) */
    public String hmac_sha1(String value, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec((key == null ? "" : key).getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            byte[] raw = mac.doFinal((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            throw new IllegalArgumentException("hmac_sha1 失败: " + e.getMessage(), e);
        }
    }

    /** 标准 CRC32 校验值(无盐, 对齐老 crc32Encode 的算法但去除历史固定盐) */
    public long crc32Encode(String code) {
        CRC32 crc = new CRC32();
        crc.update((code == null ? "" : code).getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }

    /** JS escape 风格编码(非字母数字字符转 %xx / %uXXXX, 对齐老 CoderPlugin.escape) */
    public String escape(String src) {
        if (src == null) {
            return "";
        }
        StringBuilder tmp = new StringBuilder(src.length() * 6);
        for (int i = 0; i < src.length(); i++) {
            char j = src.charAt(i);
            if (Character.isDigit(j) || Character.isLowerCase(j) || Character.isUpperCase(j)) {
                tmp.append(j);
            } else if (j < 256) {
                tmp.append('%');
                if (j < 16) {
                    tmp.append('0');
                }
                tmp.append(Integer.toHexString(j));
            } else {
                tmp.append("%u");
                tmp.append(Integer.toHexString(j));
            }
        }
        return tmp.toString();
    }

    /** JS unescape 风格解码(对齐老 CoderPlugin.unescape) */
    public String unescape(String src) {
        if (src == null) {
            return "";
        }
        StringBuilder tmp = new StringBuilder(src.length());
        int lastPos = 0, pos;
        while (lastPos < src.length()) {
            pos = src.indexOf('%', lastPos);
            if (pos == lastPos) {
                if (pos + 1 < src.length() && src.charAt(pos + 1) == 'u' && pos + 6 <= src.length()) {
                    char ch = (char) Integer.parseInt(src.substring(pos + 2, pos + 6), 16);
                    tmp.append(ch);
                    lastPos = pos + 6;
                } else if (pos + 3 <= src.length()) {
                    char ch = (char) Integer.parseInt(src.substring(pos + 1, pos + 3), 16);
                    tmp.append(ch);
                    lastPos = pos + 3;
                } else {
                    tmp.append('%');
                    lastPos = pos + 1;
                }
            } else if (pos == -1) {
                tmp.append(src.substring(lastPos));
                lastPos = src.length();
            } else {
                tmp.append(src.substring(lastPos, pos));
                lastPos = pos;
            }
        }
        return tmp.toString();
    }

    private String digest(String algorithm, String value, boolean upper) {
        try {
            MessageDigest md = MessageDigest.getInstance(algorithm);
            byte[] raw = md.digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(raw);
            return upper ? hex.toUpperCase() : hex;
        } catch (Exception e) {
            throw new IllegalStateException(algorithm + " 摘要失败: " + e.getMessage(), e);
        }
    }

    @Override
    public String code() {
        return "coder";
    }

    @Override
    public String name() {
        return "编解码插件";
    }

    @Override
    public String category() {
        return "编码";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "MD5/SHA1/SHA256 摘要、Base64/URL 编解码、HMAC-SHA1、CRC32、JS escape/unescape(纯 JDK, 无外部依赖)。";
    }
}
