package com.cmpp.framework.node;

import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.common.constant.CommonConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 节点上下文拦截器 —— 阶段9b-6
 * <p>
 * 开发者: licx 2026-12 全新重构
 * </p>
 * <p>
 * 对已登录请求按优先级解析当前节点:
 * 请求头 {@code X-Node-Id} &gt; 请求参数 {@code nodeId} &gt; Sa-Token 会话 currentNodeId,
 * 解析成功写入 {@link NodeContextHolder}; 请求结束清理。
 * 本拦截器<b>只解析、不拦截、不做越权校验</b>: 匿名发布(/p/**、/portal/**、/open/runtime/**)
 * 不建立上下文; 用户-节点授权与强制隔离在 9b-6b 落地。
 * </p>
 */
public class NodeContextInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        try {
            // 匿名访问(已放行路径)不建立节点上下文
            if (!StpUtil.isLogin()) {
                return true;
            }
            Long nodeId = parse(request.getHeader(CommonConstants.NODE_CONTEXT_HEADER));
            if (nodeId == null) {
                nodeId = parse(request.getParameter("nodeId"));
            }
            if (nodeId == null) {
                Object sessionNode = StpUtil.getSession().get(CommonConstants.SESSION_CURRENT_NODE_ID);
                nodeId = parse(sessionNode == null ? null : String.valueOf(sessionNode));
            }
            if (nodeId != null) {
                NodeContextHolder.setNodeId(nodeId);
            }
        } catch (Exception ignore) {
            // 上下文解析失败不阻断业务请求, 业务层仍可按显式 nodeId 参数/默认值处理
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                 Object handler, Exception ex) {
        NodeContextHolder.clear();
    }

    /** 容错解析节点 ID, 非法/空值返回 null */
    private Long parse(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw.trim())) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
