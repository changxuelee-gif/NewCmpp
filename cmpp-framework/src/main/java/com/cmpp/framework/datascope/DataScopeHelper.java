package com.cmpp.framework.datascope;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 数据权限 / 节点隔离助手(阶段 9b-6b-2)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * <p>
 * 设计原则(忠实旧系统"显式 nodeId + 节点级手工过滤"语义, 仅在实现层做安全增强):
 * <ol>
 *   <li><b>节点访问授权校验 {@link #checkNodeAccessible(Long)} 是安全底线, 始终生效</b>:
 *       普通用户在列表/详情接口显式传入越权 nodeId 时直接抛 10003, 与 9b-6b 节点切换器收口一致;
 *       不传 nodeId 时不拦截(沿用会话当前节点, 切换时已做授权校验)。</li>
 *   <li><b>行级 data_scope 过滤 {@link #applyDataScope} 受开关 {@code cmpp.node.isolation.enabled} 控制, 默认关闭</b>:
 *       旧库 node_id 存在雪花/0/19001 混用口径, 灰度期先在 content/form_def/sub_source 三域验证,
 *       关闭时 SQL 行为与历史完全一致, 保证平滑迁移; 开启后按角色最宽数据范围(1全部/2本节点/3本人)追加条件。</li>
 *   <li><b>会话快照解耦模块边界</b>: 本类位于 cmpp-framework, 不反向依赖 cmpp-system;
 *       登录时由 cmpp-auth 把 isAdmin/dataScope/authorizedNodeIds 写入 Sa-Token 会话, 本类只读会话。</li>
 * </ol>
 * 注意: 本助手只负责"查询条件拼装与越权拦截", 不替代 Controller 上的 {@code @SaCheckPermission} 功能权限校验。
 */
@Slf4j
@Component
public class DataScopeHelper {

    /** 行级数据权限灰度开关: 默认 false(关闭), 开启后 content/form_def/sub_source 按 data_scope 过滤 */
    @Value("${cmpp.node.isolation.enabled:false}")
    private boolean isolationEnabled;

    /** 行级隔离是否开启(供 Controller/Service 判断, 便于日志与灰度) */
    public boolean isIsolationEnabled() {
        return isolationEnabled;
    }

    /** 当前请求是否已登录(匿名发布等场景不做数据权限拦截, 交给 Sa-Token 注解) */
    public boolean isLogin() {
        try {
            return StpUtil.isLogin();
        } catch (Exception e) {
            return false;
        }
    }

    /** 当前登录用户 ID(调用方均在 @SaCheckPermission 之后, 必已登录) */
    public Long currentUserId() {
        return StpUtil.getLoginIdAsLong();
    }

    /** 会话当前节点 ID; 缺失时回退系统默认节点(1L, 与 CommonConstants.DEFAULT_NODE_ID 一致) */
    public Long currentNodeId() {
        Object v = StpUtil.getSession().get(CommonConstants.SESSION_CURRENT_NODE_ID);
        if (v != null) {
            try {
                return Long.valueOf(String.valueOf(v));
            } catch (NumberFormatException ignore) {
                // 会话脏数据时走默认值
            }
        }
        return CommonConstants.DEFAULT_NODE_ID;
    }

    /** 会话快照中的管理员标记(登录时写入; 快照缺失按非管理员安全处理) */
    public boolean isAdmin() {
        Object v = StpUtil.getSession().get(CommonConstants.SESSION_IS_ADMIN);
        return v instanceof Boolean b && b;
    }

    /**
     * 会话快照中的授权节点 ID 集合。
     *
     * @return null 表示全部节点(admin)或快照缺失; 空集合表示无任何授权; 非空为显式/回退授权列表
     */
    @SuppressWarnings("unchecked")
    public List<Long> authorizedNodeIds() {
        Object v = StpUtil.getSession().get(CommonConstants.SESSION_AUTH_NODE_IDS);
        if (v == null) {
            return null;
        }
        if (v instanceof List<?> list) {
            return list.stream().map(o -> Long.valueOf(String.valueOf(o))).toList();
        }
        return Collections.emptyList();
    }

    /**
     * 节点访问授权校验(始终生效, 安全底线)。
     * <p>
     * 规则:
     * <ul>
     *   <li>未登录: 不拦截(由 Sa-Token 注解返回 401);</li>
     *   <li>requestedNodeId 为空: 不拦截(沿用会话当前节点, 节点切换接口已校验);</li>
     *   <li>admin: 任意节点(含 0=全部)放行;</li>
     *   <li>普通用户传 0=全部: 拒绝(全部视角仅 admin, 与 9b-6b 一致);</li>
     *   <li>普通用户显式 nodeId 必须命中授权集合; 快照缺失时仅允许会话当前节点(安全缺省)。</li>
     * </ul>
     *
     * @param requestedNodeId 前端显式传入的节点 ID(可为空)
     */
    public void checkNodeAccessible(Long requestedNodeId) {
        if (!isLogin() || requestedNodeId == null) {
            return;
        }
        if (isAdmin()) {
            return;
        }
        if (CommonConstants.NODE_ID_ALL.equals(requestedNodeId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "普通用户不能访问全部节点视角");
        }
        List<Long> authIds = authorizedNodeIds();
        if (authIds == null) {
            // 非 admin 但授权快照缺失(理论上登录必写): 仅放行会话当前节点, 其余拒绝
            if (requestedNodeId.equals(currentNodeId())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该节点: " + requestedNodeId);
        }
        if (authIds.contains(requestedNodeId)) {
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该节点: " + requestedNodeId);
    }

    /**
     * 行级数据范围过滤(仅开关开启且非 admin 时追加 SQL 条件)。
     * <p>
     * scope=1 全部: 不追加(节点访问授权仍由 {@link #checkNodeAccessible} 兜底);<br>
     * scope=2 本节点: 追加 {@code nodeColumn = 有效节点};<br>
     * scope=3 本人: 追加 {@code userColumn = 当前用户 ID}。
     * <p>
     * 有效节点优先取显式 requestedNodeId(已通过授权校验), 否则取会话当前节点。
     * 使用 {@link AbstractWrapper#apply(String, Object...)} 参数化占位, 同时兼容 LambdaQueryWrapper 与 QueryWrapper;
     * 列名由调用方硬编码白名单传入(node_id/create_by), 不存在 SQL 注入面。
     *
     * @param qw             MyBatis-Plus 查询包装器(Lambda/普通均可)
     * @param requestedNodeId 前端显式节点(可为空)
     * @param nodeColumn     节点列名(如 "node_id")
     * @param userColumn     创建人列名(如 "create_by")
     */
    public void applyDataScope(AbstractWrapper<?, ?, ?> qw, Long requestedNodeId, String nodeColumn, String userColumn) {
        if (!isolationEnabled || !isLogin() || isAdmin()) {
            return;
        }
        Integer scope = readDataScope();
        if (scope == null || scope == 1) {
            // 全部范围或快照缺失: 不追加行级条件(节点授权校验仍生效), 避免灰度期误过滤历史数据
            return;
        }
        if (scope == 2) {
            Long nodeId = requestedNodeId != null ? requestedNodeId : currentNodeId();
            qw.apply(nodeColumn + " = {0}", nodeId);
        } else if (scope == 3) {
            qw.apply(userColumn + " = {0}", currentUserId());
        }
    }

    /** 读取会话中的最宽数据范围(1/2/3) */
    private Integer readDataScope() {
        Object v = StpUtil.getSession().get(CommonConstants.SESSION_DATA_SCOPE);
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v != null) {
            try {
                return Integer.valueOf(String.valueOf(v));
            } catch (NumberFormatException ignore) {
                return null;
            }
        }
        return null;
    }

    /** 阶段14e: 对外暴露会话数据范围(供 Flowable 内存查询镜像 applyDataScope 语义); 快照缺失返回 null */
    public Integer currentDataScope() {
        return readDataScope();
    }

    /** 阶段14e: scope=2 行级过滤的有效节点(显式 requestedNodeId 优先, 否则会话当前节点), 与 applyDataScope 完全同口径 */
    public Long effectiveNodeId(Long requestedNodeId) {
        return requestedNodeId != null ? requestedNodeId : currentNodeId();
    }
}
