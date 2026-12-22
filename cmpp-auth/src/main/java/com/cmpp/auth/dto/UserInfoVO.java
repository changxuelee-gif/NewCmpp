package com.cmpp.auth.dto;

import lombok.Data;

import java.util.List;

/**
 * 当前登录用户信息(前端路由/按钮权限依据)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
public class UserInfoVO {

    private Long userId;
    private String username;
    private String cnName;
    private String avatar;
    private Long nodeId;
    /** 当前会话节点上下文(阶段9b-6: 登录默认取用户归属节点, 可经 /system/node-context/current 切换) */
    private Long currentNodeId;
    /** 是否可切换节点(admin 为 true; 普通用户节点授权在 9b-6b 细化) */
    private Boolean nodeSwitchable;
    /** 角色编码集合 */
    private List<String> roles;
    /** 权限标识集合(admin 为 ["*"]) */
    private List<String> permissions;
    /** 最宽数据范围(1 全部 / 2 本节点 / 3 本人; 阶段9b-6b-2, 供前端角色/数据权限展示) */
    private Integer dataScope;
}
