package com.cmpp.business.script.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本插件注册中心(阶段7)。
 * <p>启动时收集所有 {@link ScriptPlugin} Spring Bean, 反射其 public 方法生成插件文档(对齐旧
 * ScriptPluginFactory 扫描 @PluginClass/@PluginMethod 的思路, 但改为 Spring 托管 + 注解简化)。
 * 执行脚本时按 code 取出插件实例注入 Rhino Scope。</p>
 *
 * @author licx
 */
@Component
public class ScriptPluginRegistry {

    private static final Logger log = LoggerFactory.getLogger(ScriptPluginRegistry.class);

    private final List<ScriptPlugin> plugins;
    private final Map<String, ScriptPlugin> pluginMap = new LinkedHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ScriptPluginRegistry(List<ScriptPlugin> plugins) {
        this.plugins = plugins;
    }

    @PostConstruct
    public void init() {
        for (ScriptPlugin p : plugins) {
            pluginMap.put(p.code(), p);
            log.info("[阶段7] 注册脚本插件: {} ({})", p.code(), p.name());
        }
    }

    public ScriptPlugin get(String code) {
        return pluginMap.get(code);
    }

    public List<ScriptPlugin> all() {
        return new ArrayList<>(plugins);
    }

    /**
     * 生成插件方法文档 JSON 数组: [{name, params, returnType, description}]。
     * 仅收录 public 且声明在插件实现类上的方法(排除 Object 方法)。
     */
    public String describeMethods(ScriptPlugin plugin) {
        List<Map<String, String>> methods = new ArrayList<>();
        for (Method m : plugin.getClass().getMethods()) {
            if (!Modifier.isPublic(m.getModifiers())) {
                continue;
            }
            if (m.getDeclaringClass() == Object.class) {
                continue;
            }
            // 跳过接口默认方法与 ScriptPlugin 元数据方法
            String name = m.getName();
            if (name.equals("code") || name.equals("name") || name.equals("category")
                    || name.equals("scope") || name.equals("description") || name.equals("bind")
                    || name.equals("unbind")) {
                continue;
            }
            Map<String, String> doc = new LinkedHashMap<>();
            doc.put("name", name);
            List<String> params = new ArrayList<>();
            for (Class<?> p : m.getParameterTypes()) {
                params.add(p.getSimpleName());
            }
            doc.put("params", String.join(", ", params));
            doc.put("returnType", m.getReturnType().getSimpleName());
            doc.put("description", "");
            methods.add(doc);
        }
        try {
            return objectMapper.writeValueAsString(methods);
        } catch (Exception e) {
            return "[]";
        }
    }

    /** 插件中心列表(含方法文档) */
    public List<Map<String, Object>> listDocs() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ScriptPlugin p : plugins) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", p.code());
            item.put("name", p.name());
            item.put("category", p.category());
            item.put("scope", p.scope());
            item.put("description", p.description());
            item.put("methods", describeMethods(p));
            result.add(item);
        }
        return result;
    }
}
