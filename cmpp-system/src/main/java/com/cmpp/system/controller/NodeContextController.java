package com.cmpp.system.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.Result;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.SysNode;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.mapper.SysNodeMapper;
import com.cmpp.system.service.SysUserNodeService;
import com.cmpp.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 节点(频道)上下文切换 —— 阶段9b-6 / 9b-6b 授权收口
 * <p>
 * 开发者: licx 2026-12 全新重构
 * </p>
 * <p>
 * 对齐旧系统 {@code /develop/index.jhtml?nodeId=xxx} 与 {@code /runtime/index.jhtml?nodeId=xxx}
 * 的"当前节点"操作语义: 登录后在设计时(AdminLayout)与运行时(PortalLayout)之间切换当前频道,
 * 会话保存 currentNodeId, 前端顶部节点切换器调用本接口。
 * </p>
 * <p>
 * 9b-6b 授权收口(在旧宽松语义上的安全增强):
 * 1) admin 角色可访问全部节点并可切 0=全部;
 * 2) 普通用户 options/切换仅允许 sys_user_node 授权节点; 无授权记录时宽松回退 sys_user.node_id 默认节点;
 * 3) 切 0(全部视角)仅 admin; 越权切换返回 10003。
 * 口径兼容: 新库 sys_node 主键为雪花 ID, 旧业务编码保存在 node_code/old_id(如 19001),
 * 切换入参同时接受雪花主键或旧编码, 会话统一规范化为雪花主键。
 * 节点七段环境 JSON(含数据库/搜索凭据)不在 /options、/current 简要信息中返回。
 * </p>
 */
@Tag(name = "系统管理-节点上下文")
@RestController
@RequestMapping("/api/v1/system/node-context")
@RequiredArgsConstructor
public class NodeContextController {

    private final SysNodeMapper nodeMapper;
    private final SysUserService userService;
    private final SysUserNodeService userNodeService;

    @Operation(summary = "当前节点上下文(含当前节点简要信息)")
    @GetMapping("/current")
    public Result<Map<String, Object>> current() {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userService.getById(userId);
        boolean admin = isAdmin(userId);

        Long sessionNode = readSessionNode();
        Long fallback = (user != null && user.getNodeId() != null)
                ? user.getNodeId() : CommonConstants.DEFAULT_NODE_ID;
        Long raw = sessionNode != null ? sessionNode : fallback;

        // 规范化: 0=全部; 命中节点则返回雪花主键; 未命中(脏数据/旧编码暂未映射)原样返回
        Long currentNodeId;
        SysNode node = null;
        if (raw == null) {
            currentNodeId = CommonConstants.DEFAULT_NODE_ID;
        } else if (CommonConstants.NODE_ID_ALL.equals(raw)) {
            currentNodeId = CommonConstants.NODE_ID_ALL;
        } else {
            node = resolveNode(raw);
            currentNodeId = node != null ? node.getId() : raw;
        }

        // 普通用户: 计算可访问节点, 若会话节点越权则回退到首个可访问节点。
        // 阶段14g 一致性修复: 回退时同步持久化到 Sa-Token 会话(自愈修复前已登录的旧会话/脏 session),
        // 使 GET /current 返回值、前端切换器/X-Node-Id 头与 DataScopeHelper 读取的会话当前节点三者一致;
        // 合法会话节点不触发写回, 不改变既有行为。
        List<SysNode> accessible = userNodeService.filterAccessibleNodes(userId, listEnabledNodes());
        final Long guardNodeId = currentNodeId;
        if (!admin && !CommonConstants.NODE_ID_ALL.equals(guardNodeId)
                && accessible.stream().noneMatch(n -> n.getId().equals(guardNodeId))) {
            if (!accessible.isEmpty()) {
                node = accessible.get(0);
                currentNodeId = node.getId();
            } else {
                node = null;
                currentNodeId = CommonConstants.DEFAULT_NODE_ID;
            }
            StpUtil.getSession().set(CommonConstants.SESSION_CURRENT_NODE_ID, currentNodeId);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("currentNodeId", currentNodeId);
        data.put("defaultNodeId", user != null ? user.getNodeId() : null);
        data.put("nodeSwitchable", admin || accessible.size() > 1);
        // 阶段14g: "全部节点(0)"视角仅 admin; 前端据此决定是否置顶该选项,
        // 避免向普通用户展示后端 POST /current 必然拒绝(10003)的"全部节点"入口。
        data.put("canViewAll", admin);
        data.put("node", brief(node));
        return Result.ok(data);
    }

    @Operation(summary = "切换当前节点(admin 可传 0=全部节点; 入参支持雪花ID或旧编码; 普通用户需节点授权)")
    @PostMapping("/current")
    public Result<Map<String, Object>> switchCurrent(@RequestBody(required = false) Map<String, Object> body) {
        long userId = StpUtil.getLoginIdAsLong();
        Long target = parseNodeId(body == null ? null : body.get("nodeId"));
        if (target == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "nodeId 不能为空");
        }
        Long normalized;
        SysNode node;
        if (CommonConstants.NODE_ID_ALL.equals(target)) {
            // 0=全部节点仅管理员可用(对齐旧系统系统级节点管理权限)
            if (!isAdmin(userId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "仅管理员可切换到全部节点");
            }
            normalized = CommonConstants.NODE_ID_ALL;
            node = null;
        } else {
            node = resolveNode(target);
            if (node == null) {
                throw new BusinessException(ResultCode.NODE_NOT_FOUND);
            }
            if (node.getStatus() != null && node.getStatus() != 0) {
                throw new BusinessException(ResultCode.NODE_NOT_FOUND, "节点已停用");
            }
            // 9b-6b 节点授权收口: 普通用户必须被授权(或无记录时命中默认节点)
            if (!userNodeService.isNodeAuthorized(userId, node.getId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该节点: " + node.getNodeName());
            }
            normalized = node.getId();
        }
        StpUtil.getSession().set(CommonConstants.SESSION_CURRENT_NODE_ID, normalized);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("currentNodeId", normalized);
        data.put("node", brief(node));
        return Result.ok(data);
    }

    @Operation(summary = "可切换节点下拉(登录即可; admin 返回全部, 普通用户按节点授权过滤, 不含环境凭据)")
    @GetMapping("/options")
    public Result<List<Map<String, Object>>> options() {
        long userId = StpUtil.getLoginIdAsLong();
        List<SysNode> accessible = userNodeService.filterAccessibleNodes(userId, listEnabledNodes());
        List<Map<String, Object>> list = new ArrayList<>();
        for (SysNode node : accessible) {
            list.add(brief(node));
        }
        return Result.ok(list);
    }

    /** 全部启用节点(按 id 升序) */
    private List<SysNode> listEnabledNodes() {
        return nodeMapper.selectList(new LambdaQueryWrapper<SysNode>()
                .eq(SysNode::getStatus, 0).orderByAsc(SysNode::getId));
    }

    /**
     * 按雪花主键或旧业务编码(node_code/old_id)解析节点。
     * 旧系统 nodeId(如 19001)即旧 cmpp_node 主键, 迁移后保存在 node_code/old_id。
     */
    private SysNode resolveNode(Long target) {
        if (target == null || CommonConstants.NODE_ID_ALL.equals(target)) {
            return null;
        }
        SysNode node = nodeMapper.selectById(target);
        if (node != null) {
            return node;
        }
        String code = String.valueOf(target);
        return nodeMapper.selectOne(new LambdaQueryWrapper<SysNode>()
                .and(w -> w.eq(SysNode::getNodeCode, code).or().eq(SysNode::getOldId, code))
                .last("limit 1"));
    }

    /** 读取会话中的当前节点 ID */
    private Long readSessionNode() {
        try {
            Object value = StpUtil.getSession().get(CommonConstants.SESSION_CURRENT_NODE_ID);
            return value == null ? null : Long.valueOf(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    /** 当前登录用户是否为超级管理员 */
    private boolean isAdmin(long userId) {
        try {
            List<String> roles = userService.listRoleCodes(userId);
            return roles != null && roles.contains(CommonConstants.ROLE_ADMIN);
        } catch (Exception e) {
            return false;
        }
    }

    /** 容错解析节点 ID */
    private Long parseNodeId(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            String text = String.valueOf(raw).trim();
            if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
                return null;
            }
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 节点简要信息(不暴露 remote/master/slave/search/nosql/env 等敏感 JSON) */
    private Map<String, Object> brief(SysNode node) {
        if (node == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", node.getId());
        m.put("nodeCode", node.getNodeCode());
        m.put("oldId", node.getOldId());
        m.put("nodeName", node.getNodeName());
        m.put("domain", node.getDomain());
        m.put("env", node.getEnv());
        m.put("status", node.getStatus());
        return m;
    }
}
