package com.cmpp.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.NodePortalConfig;
import com.cmpp.system.mapper.NodePortalConfigMapper;
import com.cmpp.system.service.NodePortalConfigService;
import org.springframework.stereotype.Service;

/**
 * 节点运行时门户配置 Service 实现
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Service
public class NodePortalConfigServiceImpl
        extends ServiceImpl<NodePortalConfigMapper, NodePortalConfig>
        implements NodePortalConfigService {

    /**
     * 节点初始菜单种子(对齐旧 runtime sysMenu 的业务操作集合)。
     * <p>阶段17(2026-12-21): 该常量仅用于「新建节点初始化」时由 {@link NodeInitService} 显式落库为
     * 该节点自己的 node_portal_config 行(节点级可编辑配置, 设计时可改/清空); <b>不再</b>作为运行时读取的
     * 内存兜底——运行时左侧菜单严格按节点 menu_json 配置渲染, 未配置即空态, 系统固定功能由 PortalLayout
     * 侧边栏底部「系统功能」区承载。</p>
     * path 指向新系统 PortalLayout 子路由; 未就绪的子页由门户占位提示, 不产生死链报错。
     */
    private static final String DEFAULT_MENU_JSON = """
            [
              {"key":"workbench","title":"运行工作台","icon":"HomeFilled","path":"/runtime"},
              {"key":"form-fill","title":"表单填报","icon":"EditPen","path":"/runtime/form"},
              {"key":"todo","title":"待办审批","icon":"Bell","path":"/runtime/todo"},
              {"key":"message","title":"站内消息","icon":"ChatDotRound","path":"/runtime/message"},
              {"key":"search","title":"内容搜索","icon":"Search","path":"/runtime/search"},
              {"key":"page","title":"发布页面","icon":"Files","path":"/runtime/page"}
            ]
            """;

    @Override
    public NodePortalConfig getByNodeId(Long nodeId) {
        Long target = nodeId == null ? 0L : nodeId;
        NodePortalConfig config = this.getOne(new LambdaQueryWrapper<NodePortalConfig>()
                .eq(NodePortalConfig::getNodeId, target)
                .last("limit 1"));
        // 阶段17: 运行时左侧菜单严格「按节点配置加载」——无持久化记录时返回空配置(menuJson=null),
        // 不再内存兜底写死默认菜单。未配置节点的运行时左侧显示空态引导, 系统固定功能(工作台/待办/消息/
        // 搜索/节点列表/设计时/退出)由 PortalLayout 侧边栏底部固定区承载, 不混入节点动态菜单。
        // 新建节点的初始菜单种子由 NodeInitService 显式落库(defaultConfig), 属节点级可编辑配置, 不在此读取兜底。
        return config != null ? config : emptyConfig(target, null);
    }

    /**
     * 无持久化配置时的空对象(仅承载 nodeId, menuJson 为空), 供运行时/设计时回显; 不落库。
     */
    private NodePortalConfig emptyConfig(Long nodeId, String nodeCode) {
        NodePortalConfig config = new NodePortalConfig();
        config.setNodeId(nodeId == null ? 0L : nodeId);
        config.setNodeCode(nodeCode);
        config.setMenuJson(null);
        config.setWelcomeUrl("");
        config.setHeadInject("");
        config.setBodyInject("");
        config.setChangelogJson("");
        config.setStatus(0);
        return config;
    }

    @Override
    public NodePortalConfig saveByNode(NodePortalConfig config) {
        if (config == null || config.getNodeId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "nodeId 不能为空");
        }
        NodePortalConfig exist = this.getOne(new LambdaQueryWrapper<NodePortalConfig>()
                .eq(NodePortalConfig::getNodeId, config.getNodeId())
                .last("limit 1"));
        if (exist != null) {
            config.setId(exist.getId());
            this.updateById(config);
        } else {
            if (config.getStatus() == null) {
                config.setStatus(0);
            }
            this.save(config);
        }
        return config;
    }

    @Override
    public NodePortalConfig defaultConfig(Long nodeId, String nodeCode) {
        NodePortalConfig config = new NodePortalConfig();
        config.setNodeId(nodeId == null ? 0L : nodeId);
        config.setNodeCode(nodeCode);
        config.setMenuJson(DEFAULT_MENU_JSON);
        config.setWelcomeUrl("");
        config.setHeadInject("");
        config.setBodyInject("");
        config.setChangelogJson("");
        config.setStatus(0);
        return config;
    }
}
