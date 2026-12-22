package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

/**
 * 节点环境变量脚本插件(阶段 10a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。忠实对齐旧 {@code com.ifeng.cmpp.util.env.EnvPlugin}
 * (scope=wf,form,interface,task): 旧脚本中 {@code pluginFactory.getP("env").getEnvByKey(nodeId,key)}
 * 与 {@code setEnv(nodeId,key,value,desc)} 在新引擎中以 JS 全局 {@code env.getEnvByKey(...)} 调用。
 * 节点入参兼容新雪花 id 与旧 node_code/old_id(如 19001), 由 NodeEnvService 解析。
 * </p>
 */
@Component
public class EnvPlugin implements ScriptPlugin {

    private final NodeEnvService nodeEnvService;

    public EnvPlugin(NodeEnvService nodeEnvService) {
        this.nodeEnvService = nodeEnvService;
    }

    /**
     * 按节点 ID 与环境变量 Key 取值(对齐旧 EnvPlugin.getEnvByKey)。
     *
     * @param nodeId 节点 id / node_code / old_id
     * @param key    环境变量 key
     * @return 环境变量值字符串; 不存在返回 null
     */
    public String getEnvByKey(long nodeId, String key) {
        return nodeEnvService.getEnvValue(nodeId, key);
    }

    /**
     * 写入节点环境变量并热刷新缓存(对齐旧 EnvPlugin.setEnv)。
     *
     * @param nodeId 节点 id / node_code / old_id
     * @param key    环境变量 key
     * @param value  环境变量值
     * @param desc   说明
     */
    public void setEnv(long nodeId, String key, String value, String desc) {
        nodeEnvService.setEnv(nodeId, key, value, desc);
    }

    @Override
    public String code() {
        return "env";
    }

    @Override
    public String name() {
        return "节点环境变量";
    }

    @Override
    public String category() {
        return "环境";
    }

    @Override
    public String scope() {
        return "wf,form,interface,task";
    }

    @Override
    public String description() {
        return "按节点读取/写入环境变量(对齐旧 EnvPlugin); 节点入参兼容雪花id与旧编码19001。";
    }
}
