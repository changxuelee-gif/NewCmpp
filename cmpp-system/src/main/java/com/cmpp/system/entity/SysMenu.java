package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 菜单/权限(对应旧库 cmpp_menu, 阶段1 新表 sys_menu)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * menuType: M=目录 C=菜单 F=按钮; perms 为权限标识, 如 system:user:add。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_menu")
public class SysMenu extends BaseEntity {

    /** 父菜单 ID, 0 为根 */
    private Long parentId;
    /** 菜单名称 */
    private String menuName;
    /** 类型: M 目录 C 菜单 F 按钮 */
    private String menuType;
    /** 前端路由路径 */
    private String path;
    /** 前端组件路径(相对 src/views) */
    private String component;
    /** 权限标识 */
    private String perms;
    /** 图标(Element Plus 图标名) */
    private String icon;
    /** 排序号(升序) */
    private Integer sortNo;
    /** 是否在侧边栏可见: 0 显示 1 隐藏 */
    private Integer visible;
    /** 状态: 0 正常 1 停用 */
    private Integer status;
}
