package com.cmpp.business.nodeenv.service;

import com.cmpp.business.nodeenv.model.NodeEnvSnapshot;

import java.util.List;
import java.util.Map;

/**
 * 节点物理环境运行时服务(阶段 10a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。忠实对齐旧 {@code com.ifeng.cmpp.util.env.NodeEnv}:
 * 启动/refresh 时从 cmpp_node(sys_node) 加载七段 JSON 到内存;
 * {@link #getEnvValue} 供旧 EnvPlugin 脚本插件与 FreeMarker {@code <@env>} 指令按节点+key 取值;
 * {@link #setEnv} 落库后 refresh 热更新(对齐旧 NodeEnv.setEnv -> refresh);
 * {@link #testConnection} 对主/从库、搜索、NoSQL、远程主机做轻量连通性探测。
 * </p>
 * <p>
 * 与旧实现差异(实现层现代化, 操作语义不变): 旧 NodeEnv 为单例 + c3p0 + 静态 Map;
 * 新实现为 Spring Bean + JdbcTemplate + volatile 缓存, 节点 id 同时兼容新雪花主键、
 * node_code(如 19001) 与 old_id(旧 cmpp_node.id), 便于旧脚本迁移后仍传业务编码。
 * </p>
 */
public interface NodeEnvService {

    /** 重新从 sys_node 加载全部节点环境到内存缓存(对齐旧 NodeEnv.refresh) */
    void refresh();

    /**
     * 解析节点入参为新系统雪花主键。
     * 依次按: 雪花 id 命中缓存 -> node_code 匹配 -> old_id 匹配 -> 库内 id 兜底。
     *
     * @param input 节点 id / node_code / old_id
     * @return sys_node.id 雪花主键; 找不到返回 null
     */
    Long resolveNodeId(Long input);

    /** 获取节点环境快照(七段结构化); 节点不存在返回 null */
    NodeEnvSnapshot getSnapshot(Long nodeId);

    /** 列出节点环境变量数组(管理端可视化表格) */
    List<Map<String, Object>> listEnv(Long nodeId);

    /** 按节点 + key 获取环境变量项(含 key/value/desc), 不存在返回 null */
    Map<String, Object> getEnvItem(Long nodeId, String key);

    /** 按节点 + key 获取环境变量值字符串(旧 EnvPlugin.getEnvByKey / <@env> 指令使用) */
    String getEnvValue(Long nodeId, String key);

    /** 新增/更新单个环境变量并热刷新缓存(对齐旧 NodeEnv.setEnv) */
    void setEnv(Long nodeId, String key, String value, String desc);

    /** 批量整体保存环境变量数组(前端可视化表格), 落库后刷新缓存 */
    void saveEnvBatch(Long nodeId, List<Map<String, Object>> envList);

    /** 删除指定 key 的环境变量并刷新缓存 */
    void deleteEnvItem(Long nodeId, String key);

    /**
     * 连接性测试(不引入额外中间件依赖):
     * master/slave 走 JDBC; publicSearch/privateSearch 走 HTTP; nosql/remote 走 TCP 端口连通。
     *
     * @param nodeId  节点 id/编码/oldId
     * @param segment master/slave/publicSearch/privateSearch/nosql/remote
     * @return {success,message,elapsedMs,target}
     */
    Map<String, Object> testConnection(Long nodeId, String segment);
}
