package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文本处理插件(阶段18c-2)。JS 中以 {@code text.xxx()} 调用。
 * <p>开发者: licx 2026-12。老系统 {@code com.ifeng.cmpp.script.plugin.TextPlugin} 的热词加链接/标签提取
 * 强依赖外部 Cmpp_Text HTTP 服务与 htmlparser 库, 无法零依赖迁移; 本插件改提供<b>纯本地中文文本高频能力</b>,
 * 与已有 string 插件(基础字符串操作)互补, 聚焦中文统计、脱敏、截断、全半角转换。</p>
 *
 * <p>安全分级: 纯 JDK 字符串处理, 无网络/文件/进程访问, 可在沙箱开放。</p>
 *
 * @author licx
 */
@Component
public class TextPlugin implements ScriptPlugin {

    private static final Pattern CHINESE = Pattern.compile("[\\u4e00-\\u9fff]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** 统计字符数(按 Unicode 码点, 中文/Emoji 均计 1) */
    public int length(String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    /** 统计中文字符数 */
    public int countChinese(String text) {
        if (text == null) {
            return 0;
        }
        Matcher m = CHINESE.matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    /** 提取所有中文字符并拼接 */
    public String extractChinese(String text) {
        if (text == null) {
            return "";
        }
        Matcher m = CHINESE.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            sb.append(m.group());
        }
        return sb.toString();
    }

    /** 压缩连续空白为单个空格并去除首尾空白 */
    public String normalizeWhitespace(String text) {
        return text == null ? "" : WHITESPACE.matcher(text).replaceAll(" ").trim();
    }

    /** 按字符数截断(码点安全), 超出追加省略号; maxLen 小于等于 0 时原样返回 */
    public String truncate(String text, int maxLen) {
        if (text == null || maxLen <= 0) {
            return text == null ? "" : text;
        }
        if (text.codePointCount(0, text.length()) <= maxLen) {
            return text;
        }
        int[] codePoints = text.codePoints().limit(maxLen).toArray();
        return new String(codePoints, 0, codePoints.length) + "...";
    }

    /** 全角转半角(含全角空格与 ASCII 区段) */
    public String toHalfWidth(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u3000') {
                sb.append(' ');
            } else if (c >= '\uFF01' && c <= '\uFF5E') {
                sb.append((char) (c - 0xFEE0));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 半角转全角(ASCII 可打印区段, 空格转全角空格) */
    public String toFullWidth(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ') {
                sb.append('\u3000');
            } else if (c >= '!' && c <= '~') {
                sb.append((char) (c + 0xFEE0));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 手机号脱敏: 保留前 3 后 4, 如 138****5678; 长度不足时整体掩码 */
    public String maskPhone(String phone) {
        if (phone == null) {
            return "";
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 7) {
            return "****";
        }
        return digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4);
    }

    /** 邮箱脱敏: 本地名保留首字符, 如 a***@example.com */
    public String maskEmail(String email) {
        if (email == null) {
            return "";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "****";
        }
        String local = email.substring(0, at);
        String domain = email.substring(at);
        return local.charAt(0) + "***" + domain;
    }

    /** 身份证号脱敏: 保留前 6 后 4, 中间 8 位掩码(18 位); 其他长度整体掩码 */
    public String maskIdCard(String idCard) {
        if (idCard == null) {
            return "";
        }
        String s = idCard.trim();
        if (s.length() == 18) {
            return s.substring(0, 6) + "********" + s.substring(14);
        }
        if (s.length() >= 10) {
            return s.substring(0, 4) + "****" + s.substring(s.length() - 4);
        }
        return "****";
    }

    /** 按中英文标点切分为句子(保留标点), 对齐老 TextPlugin.splitParagraph 的分句思路但纯本地实现 */
    public List<String> splitSentences(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        String[] parts = text.split("(?<=[。！？!?；;\\n])");
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) {
                result.add(t);
            }
        }
        return result;
    }

    @Override
    public String code() {
        return "text";
    }

    @Override
    public String name() {
        return "中文文本插件";
    }

    @Override
    public String category() {
        return "文本";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "中文统计/提取、空白归一、码点截断、全半角转换、手机号/邮箱/身份证脱敏、中英文分句(纯本地, 不依赖外部热词服务)。";
    }
}
