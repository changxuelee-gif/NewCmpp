package com.cmpp.business.publish.engine;

import com.cmpp.business.nodeenv.service.NodeEnvService;
import freemarker.core.Environment;
import freemarker.template.ObjectWrapper;
import freemarker.template.SimpleScalar;
import freemarker.template.TemplateDirectiveBody;
import freemarker.template.TemplateDirectiveModel;
import freemarker.template.TemplateException;
import freemarker.template.TemplateHashModel;
import freemarker.template.TemplateModel;
import freemarker.template.TemplateModelException;
import freemarker.template.TemplateNumberModel;
import freemarker.template.TemplateScalarModel;

import java.io.IOException;
import java.io.Writer;
import java.util.Map;

/**
 * 节点环境复合模型(阶段 10b)。
 * <p>
 * 开发者: licx 2026-12 全新重构。忠实对齐旧 {@code com.ifeng.cmpp.freemarker.GlobalVarModel}
 * (旧 {@code FreeMarkerHelper} 中 {@code cfg.setSharedVariable("env", new GlobalVarModel())}):
 * </p>
 * <pre>
 *   旧模板指令:  &lt;@env nodeId="19001" var="siteRoot"/&gt;   -&gt; NodeEnv.getEnvByKey 输出 value
 * </pre>
 * <p>
 * 同时兼容阶段 8 动态发布运行时上下文的 hash 写法(二者在旧系统中同名 {@code env},
 * 新系统阶段 8 曾把运行时上下文放进 data pool 的 {@code env} Map, 与指令同名冲突;
 * 本类让同一个对象同时实现 {@link TemplateDirectiveModel} 与 {@link TemplateHashModel},
 * 一次性解决两种语法共存):
 * </p>
 * <pre>
 *   ${env.pageName} / ${env.nodeId} / ${env.ip} ...   -&gt; 本次渲染的运行时上下文
 *   ${env.siteRoot}                                   -&gt; 按当前页面节点取 NodeEnv 变量(增强)
 * </pre>
 * <p>
 * 线程安全: 每次渲染由 {@link PublishRenderService} new 一个请求级实例,
 * 运行时上下文 Map 构造后只读; {@link NodeEnvService} 为单例服务。
 * </p>
 */
public class EnvDirectiveModel implements TemplateDirectiveModel, TemplateHashModel {

    private final NodeEnvService nodeEnvService;
    private final Map<String, Object> runtimeContext;
    private final Long defaultNodeId;
    private final ObjectWrapper objectWrapper;

    public EnvDirectiveModel(NodeEnvService nodeEnvService,
                             Map<String, Object> runtimeContext,
                             Long defaultNodeId,
                             ObjectWrapper objectWrapper) {
        this.nodeEnvService = nodeEnvService;
        this.runtimeContext = runtimeContext;
        this.defaultNodeId = defaultNodeId;
        this.objectWrapper = objectWrapper;
    }

    /**
     * hash 形态: ${env.xxx}。优先取本次渲染运行时上下文(阶段8), 其次按当前页面节点取 NodeEnv 变量。
     */
    @Override
    public TemplateModel get(String key) throws TemplateModelException {
        if (key == null || key.isBlank()) {
            return null;
        }
        // 1) 运行时上下文: pageCode/pageName/pageUrl/domain/nodeId/path/query/ip/time
        if (runtimeContext != null && runtimeContext.containsKey(key)) {
            Object value = runtimeContext.get(key);
            return value == null ? null : objectWrapper.wrap(value);
        }
        // 2) 节点环境变量(增强): ${env.siteRoot} 等价于按当前页面 nodeId 取 env
        if (defaultNodeId != null) {
            String value = nodeEnvService.getEnvValue(defaultNodeId, key);
            if (value != null) {
                return new SimpleScalar(value);
            }
        }
        // 返回 null 表示变量不存在, FreeMarker 按其标准缺失语义处理(模板可用 ! 默认值)
        return null;
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    /**
     * 指令形态: &lt;@env nodeId="19001" var="key"/&gt;。
     * 对齐旧 GlobalVarModel: 先输出环境变量 value, 再渲染标签体(旧代码 body 为空时渲染空体)。
     */
    @Override
    @SuppressWarnings("rawtypes")
    public void execute(Environment env, Map params, TemplateModel[] loopVars,
                       TemplateDirectiveBody body) throws TemplateException, IOException {
        Long nodeId = parseNodeId(params == null ? null : params.get("nodeId"));
        if (nodeId == null) {
            // 指令未显式传 nodeId 时回退当前页面节点(旧指令必传, 此处为容错增强)
            nodeId = defaultNodeId;
        }
        String var = asString(params == null ? null : params.get("var"));
        if (var == null || var.isBlank()) {
            // 兼容部分模板使用 key 参数名
            var = asString(params == null ? null : params.get("key"));
        }

        String value = null;
        if (nodeId != null && var != null && !var.isBlank()) {
            value = nodeEnvService.getEnvValue(nodeId, var.trim());
        }

        Writer out = env.getOut();
        // 旧 GlobalVarModel: out.write(result); result 为 null 时旧实现会抛 NPE, 新实现容错输出空串
        out.write(value == null ? "" : value);
        if (body != null) {
            body.render(out);
        }
    }

    /** 解析 nodeId 参数: 兼容数字模板模型与字符串(雪花 id / 19001 业务编码均为纯数字)。 */
    private Long parseNodeId(Object model) {
        if (model == null) {
            return null;
        }
        try {
            if (model instanceof TemplateNumberModel numberModel) {
                return numberModel.getAsNumber().longValue();
            }
            String text = asString(model);
            if (text == null || text.isBlank()) {
                return null;
            }
            return Long.parseLong(text.trim());
        } catch (Exception e) {
            // 含 NumberFormatException 与 TemplateModelException; 当前 node_code/old_id 均为数字,
            // 若未来出现非数字编码, 可在此扩展 NodeEnvService 按 node_code/old_id 解析
            return null;
        }
    }

    private String asString(Object model) {
        if (model == null) {
            return null;
        }
        try {
            if (model instanceof TemplateScalarModel scalarModel) {
                return scalarModel.getAsString();
            }
            if (model instanceof TemplateNumberModel numberModel) {
                return numberModel.getAsNumber().toString();
            }
            return model.toString();
        } catch (TemplateModelException e) {
            return null;
        }
    }
}
