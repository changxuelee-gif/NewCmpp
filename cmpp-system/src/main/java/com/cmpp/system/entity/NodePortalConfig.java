package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 节点运行时门户配置(对应旧 RuntimeMgrAction 的 sysMenu / runtimeConfig)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * </p>
 * <p>
 * 每个频道节点一行: menuJson 为运行时菜单(旧 sysMenu 脚本), welcomeUrl/headInject/bodyInject/
 * changelogJson 对应旧 runtimeConfig。设计时在 AdminLayout 编辑, 运行时 PortalLayout 登录读取。
 * </p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("node_portal_config")
public class NodePortalConfig extends BaseEntity {

    /** 所属频道节点 ID(sys_node.id); 0=全局默认 */
    private Long nodeId;

    /** 旧节点编码冗余(如 19001) */
    private String nodeCode;

    /** 运行时菜单 JSON(对齐旧 ScriptType.sysMenu) */
    private String menuJson;

    /** 运行时欢迎页 URL(对齐 runtimeConfig.welcomeUrl) */
    private String welcomeUrl;

    /** 运行时头部注入 HTML(headInject) */
    private String headInject;

    /** 运行时底部注入 HTML(bodyInject) */
    private String bodyInject;

    /** 更新日志 JSON(changelogInject) */
    private String changelogJson;

    /** 状态: 0 启用 1 停用 */
    private Integer status;

    /** 备注 */
    private String remark;
}
