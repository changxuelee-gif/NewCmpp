package com.cmpp.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.cmpp.system.entity.NodePortalConfig;

/**
 * 节点运行时门户配置 Service
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public interface NodePortalConfigService extends IService<NodePortalConfig> {

    /**
     * 按节点读取门户配置; 不存在时返回空配置对象(menuJson=null, 不落库, id 为 null)。
     * <p>阶段17: 运行时左侧菜单严格配置驱动, 不再内存兜底写死默认菜单; 未配置节点由前端展示空态,
     * 系统固定功能在 PortalLayout 侧边栏底部承载。新建节点的初始菜单种子走 {@link #defaultConfig} 显式落库。</p>
     *
     * @param nodeId 节点 ID(sys_node.id), 0 表示全局默认
     */
    NodePortalConfig getByNodeId(Long nodeId);

    /**
     * 按 nodeId 新增或更新(upsert), 返回持久化后的配置。
     */
    NodePortalConfig saveByNode(NodePortalConfig config);

    /**
     * 构造节点默认门户配置(默认运行时菜单 + 空注入), 供新建节点初始化使用。
     */
    NodePortalConfig defaultConfig(Long nodeId, String nodeCode);
}
