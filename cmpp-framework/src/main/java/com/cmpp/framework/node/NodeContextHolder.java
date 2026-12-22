package com.cmpp.framework.node;

/**
 * 节点(频道)上下文持有者 —— 阶段9b-6
 * <p>
 * 开发者: licx 2026-12 全新重构
 * </p>
 * <p>
 * 旧 CMPP 系统中 nodeId 主要由请求参数 / 表单配置对象(fc.getNodeId())显式传入,
 * 并非统一租户拦截器自动注入。新系统在"显式 nodeId 查询"之外, 增加请求级 ThreadLocal
 * 上下文, 供新模块取当前节点默认值与统一审计使用; <b>它不替代</b>业务查询里的显式 node_id 条件,
 * 也不做强制行级隔离(全局隔离拦截器作为可配置灰度能力, 见 9b-6b)。
 * </p>
 */
public final class NodeContextHolder {

    /** 当前请求的节点 ID; 未解析到则为 null(业务层按显式参数/默认值兜底) */
    private static final ThreadLocal<Long> CURRENT_NODE_ID = new ThreadLocal<>();

    private NodeContextHolder() {
    }

    /** 设置当前请求节点 ID(仅在非 null 时写入) */
    public static void setNodeId(Long nodeId) {
        if (nodeId != null) {
            CURRENT_NODE_ID.set(nodeId);
        }
    }

    /** 获取当前请求节点 ID, 可能为 null */
    public static Long getNodeId() {
        return CURRENT_NODE_ID.get();
    }

    /** 获取当前节点 ID, 为空时返回 fallback */
    public static Long getNodeIdOrDefault(Long fallback) {
        Long nodeId = CURRENT_NODE_ID.get();
        return nodeId != null ? nodeId : fallback;
    }

    /** 请求结束清理, 避免线程池复用导致节点串号 */
    public static void clear() {
        CURRENT_NODE_ID.remove();
    }
}
