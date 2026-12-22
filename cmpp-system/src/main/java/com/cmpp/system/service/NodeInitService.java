package com.cmpp.system.service;

import com.cmpp.system.entity.NodePortalConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 节点初始化服务 —— 阶段9b-6
 * <p>
 * 开发者: licx 2026-12 全新重构
 * </p>
 * <p>
 * 对齐旧 {@code xform/SysInitializationService.init(nodeId, rootSite)}: 旧系统在新增节点后
 * 初始化该节点的文档/栏目/自定义索引系统表单、物理表、视图、列表、搜索索引、模板脚本与站点 env。
 * 新系统在 greenfield 单体架构下, 本阶段先落地"运行时门户配置 + 默认菜单"初始化;
 * 系统表单/物理表/搜索索引分别由表单引擎(阶段5)与搜索子域(9b-5)承担, 物理多数据源/远程 CmppRT 留阶段10。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NodeInitService {

    private final NodePortalConfigService portalConfigService;

    /**
     * 新建节点后初始化其运行时门户配置(幂等: 已存在配置则不覆盖, 保护设计时修改)。
     *
     * @param nodeId   新节点雪花 ID
     * @param nodeCode 旧节点编码(如 19001), 仅用于冗余与日志
     */
    @Transactional(rollbackFor = Exception.class)
    public void initNode(Long nodeId, String nodeCode) {
        if (nodeId == null) {
            return;
        }
        try {
            NodePortalConfig exist = portalConfigService.getByNodeId(nodeId);
            // getByNodeId 在无持久化记录时返回 id=null 的内存默认对象
            if (exist.getId() != null) {
                log.info("[CMPP] 节点门户配置已存在, 跳过初始化: nodeId={}, nodeCode={}", nodeId, nodeCode);
                return;
            }
            NodePortalConfig config = portalConfigService.defaultConfig(nodeId, nodeCode);
            portalConfigService.save(config);
            log.info("[CMPP] 节点初始化完成(运行时门户默认菜单): nodeId={}, nodeCode={}", nodeId, nodeCode);
        } catch (Exception e) {
            // 初始化失败不阻断节点主数据创建(与旧系统 init 异常不影响节点台账的容错一致), 仅记录
            log.warn("[CMPP] 节点初始化失败(不阻断节点创建): nodeId={}, nodeCode={}, err={}",
                    nodeId, nodeCode, e.getMessage());
        }
    }
}
