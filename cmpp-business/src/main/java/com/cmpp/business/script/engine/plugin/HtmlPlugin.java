package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTML 处理插件(阶段18c-2)。JS 中以 {@code html.xxx()} 调用。
 * <p>开发者: licx 2026-12。对齐老系统 {@code com.ifeng.cmpp.script.plugin.HtmlPlugin} 的 HTML 校验/清洗诉求,
 * 新系统用纯 JDK 正则 + 栈实现, 不引入 jsoup 等第三方依赖。</p>
 *
 * <p>安全分级: 纯字符串处理, 不触网/不读文件; 输出供脚本二次处理。
 * 注意: {@link #check(String)} 是<b>基础标签配对检查</b>(栈式校验常见容器标签), 非完整 HTML 规范校验器,
 * 对 HTML5 自闭合/可选闭合标签(如 p/li/td)按宽松规则处理, 结果仅作脚本侧提示。</p>
 *
 * @author licx
 */
@Component
public class HtmlPlugin implements ScriptPlugin {

    private static final Pattern TAG_PATTERN = Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9]*)((?:[^>\"']|\"[^\"]*\"|'[^']*')*?)(/?)\\s*>");
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile(
            "<(script|style)[^>]*>[\\s\\S]*?</\\1\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMMENT_PATTERN = Pattern.compile("<!--[\\s\\S]*?-->");
    private static final Pattern TAG_ANY_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");

    /** 自闭合/空元素, 不参与配对栈 */
    private static final Map<String, Boolean> VOID_TAGS = new HashMap<>();
    static {
        String[] voids = {"area", "base", "br", "col", "embed", "hr", "img", "input", "link",
                "meta", "param", "source", "track", "wbr"};
        for (String v : voids) {
            VOID_TAGS.put(v, true);
        }
    }

    /** HTML 特殊字符转义 */
    public String escape(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 常用 HTML 命名实体映射(超过 Map.of 10 对上限, 用静态块初始化) */
    private static final Map<String, String> NAMED_ENTITIES = new HashMap<>();
    static {
        String[][] pairs = {
                {"&lt;", "<"}, {"&gt;", ">"}, {"&amp;", "&"}, {"&quot;", "\""}, {"&#39;", "'"},
                {"&nbsp;", " "}, {"&copy;", "©"}, {"&reg;", "®"}, {"&trade;", "™"},
                {"&mdash;", "—"}, {"&ndash;", "–"}, {"&hellip;", "…"}, {"&ldquo;", "“"}, {"&rdquo;", "”"},
                {"&lsquo;", "‘"}, {"&rsquo;", "’"}, {"&middot;", "·"}, {"&deg;", "°"}
        };
        for (String[] p : pairs) {
            NAMED_ENTITIES.put(p[0], p[1]);
        }
    }

    /** HTML 实体反转义(常用命名实体 + 数字实体) */
    public String unescape(String text) {
        if (text == null) {
            return "";
        }
        String s = text;
        for (Map.Entry<String, String> e : NAMED_ENTITIES.entrySet()) {
            s = s.replace(e.getKey(), e.getValue());
        }
        // 数字实体
        Matcher m = Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            try {
                String num = m.group(1);
                int code = num.startsWith("x") ? Integer.parseInt(num.substring(1), 16) : Integer.parseInt(num);
                m.appendReplacement(out, Matcher.quoteReplacement(String.valueOf((char) code)));
            } catch (NumberFormatException e) {
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
            }
        }
        m.appendTail(out);
        return out.toString();
    }

    /** 去除所有 HTML 标签(保留标签内文本), 并解码实体 */
    public String stripTags(String html) {
        if (html == null) {
            return "";
        }
        String noScriptStyle = SCRIPT_STYLE_PATTERN.matcher(html).replaceAll(" ");
        String noComment = COMMENT_PATTERN.matcher(noScriptStyle).replaceAll(" ");
        String noTag = TAG_ANY_PATTERN.matcher(noComment).replaceAll("");
        return unescape(noTag);
    }

    /** 提取纯文本: 去 script/style/注释/标签 + 解码实体 + 压缩空白, 适合内容摘要/搜索索引 */
    public String extractText(String html) {
        String text = stripTags(html);
        return WHITESPACE_PATTERN.matcher(text).replaceAll(" ").trim();
    }

    /**
     * 基础标签配对检查(对齐老 html.check 语义: 返回每行一条问题, 空串表示未发现明显错误)。
     * 栈式校验容器标签开闭配对; 自闭合与 void 元素跳过; 可选闭合标签(p/li/td 等)宽松处理。
     */
    public String check(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Deque<String> stack = new ArrayDeque<>();
        StringBuilder problems = new StringBuilder();
        Matcher m = TAG_PATTERN.matcher(html);
        while (m.find()) {
            boolean closing = "/".equals(m.group(1));
            String tag = m.group(2).toLowerCase();
            boolean selfClose = "/".equals(m.group(4));
            if (VOID_TAGS.containsKey(tag) || selfClose) {
                continue;
            }
            if (!closing) {
                stack.push(tag);
            } else {
                if (stack.isEmpty()) {
                    problems.append("多余的闭合标签 </").append(tag).append(">\n");
                } else if (stack.peek().equals(tag)) {
                    stack.pop();
                } else {
                    // 栈顶不匹配: 尝试在栈中查找同名开标签
                    if (stack.contains(tag)) {
                        while (!stack.isEmpty() && !stack.peek().equals(tag)) {
                            problems.append("标签 <").append(stack.pop()).append("> 未闭合\n");
                        }
                        if (!stack.isEmpty()) {
                            stack.pop();
                        }
                    } else {
                        problems.append("闭合标签 </").append(tag).append("> 没有匹配的开标签\n");
                    }
                }
            }
        }
        while (!stack.isEmpty()) {
            problems.append("标签 <").append(stack.pop()).append("> 未闭合\n");
        }
        return problems.toString().trim();
    }

    @Override
    public String code() {
        return "html";
    }

    @Override
    public String name() {
        return "HTML处理插件";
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
        return "HTML 转义/反转义、去标签、纯文本提取、基础标签配对检查(纯 JDK 正则+栈, 无第三方依赖)。";
    }
}
