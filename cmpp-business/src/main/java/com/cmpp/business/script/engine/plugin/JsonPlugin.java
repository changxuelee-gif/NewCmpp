package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/**
 * JSON 插件(阶段7)。JS 中以 {@code json.stringify(obj)} / {@code json.parse(text)} 调用。
 * 基于 Spring 自带 Jackson, 与平台统一序列化一致。
 *
 * @author licx
 */
@Component
public class JsonPlugin implements ScriptPlugin {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String stringify(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            throw new IllegalArgumentException("JSON 序列化失败: " + e.getMessage(), e);
        }
    }

    public Object parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(text, Object.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("JSON 解析失败: " + e.getMessage(), e);
        }
    }

    public String pretty(Object obj) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (Exception e) {
            throw new IllegalArgumentException("JSON 格式化失败: " + e.getMessage(), e);
        }
    }

    @Override
    public String code() {
        return "json";
    }

    @Override
    public String name() {
        return "JSON 插件";
    }

    @Override
    public String category() {
        return "数据";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "JSON 序列化/反序列化/美化输出。";
    }
}
