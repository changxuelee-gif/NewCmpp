package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 字符串插件(阶段7)。JS 中以 {@code string.xxx()} 调用, 对应旧 StringPlugin/TextPlugin 的常用子集。
 * 全部为纯 JDK 实现, 无外部依赖。
 *
 * @author licx
 */
@Component
public class StringPlugin implements ScriptPlugin {

    public boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public boolean isNotBlank(String s) {
        return !isBlank(s);
    }

    public String trim(String s) {
        return s == null ? "" : s.trim();
    }

    public String upper(String s) {
        return s == null ? "" : s.toUpperCase();
    }

    public String lower(String s) {
        return s == null ? "" : s.toLowerCase();
    }

    public String replace(String s, String target, String replacement) {
        return s == null ? "" : s.replace(target == null ? "" : target, replacement == null ? "" : replacement);
    }

    public boolean contains(String s, String sub) {
        return s != null && sub != null && s.contains(sub);
    }

    public boolean startsWith(String s, String prefix) {
        return s != null && prefix != null && s.startsWith(prefix);
    }

    public boolean endsWith(String s, String suffix) {
        return s != null && suffix != null && s.endsWith(suffix);
    }

    public int length(String s) {
        return s == null ? 0 : s.length();
    }

    public String substring(String s, int begin, int end) {
        if (s == null) {
            return "";
        }
        int b = Math.max(0, begin);
        int e = Math.min(s.length(), end);
        return b >= e ? "" : s.substring(b, e);
    }

    /** 按分隔符切分, 返回 JS 数组 */
    public List<String> split(String s, String regex) {
        if (s == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Arrays.asList(s.split(regex == null ? "," : regex)));
    }

    /** 用分隔符拼接数组 */
    public String join(List<?> list, String delimiter) {
        if (list == null || list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sb.append(delimiter == null ? "," : delimiter);
            }
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    public String format(String template, Object... args) {
        if (template == null) {
            return "";
        }
        String result = template;
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                result = result.replace("{" + i + "}", String.valueOf(args[i]));
            }
        }
        return result;
    }

    @Override
    public String code() {
        return "string";
    }

    @Override
    public String name() {
        return "字符串插件";
    }

    @Override
    public String category() {
        return "字符串";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "常用字符串处理: 判空/裁剪/大小写/替换/包含/截取/切分/拼接/占位符格式化。";
    }
}
