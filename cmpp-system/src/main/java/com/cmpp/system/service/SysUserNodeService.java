package com.cmpp.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.cmpp.system.entity.SysNode;
import com.cmpp.system.entity.SysUserNode;

import java.util.List;

/**
 * 用户-节点授权服务(新系统安全增强层)
 * <p>开发者: licx 2026-12 全新重构</p>
 * 语义: admin 全节点; 普通用户有授权记录严格按记录, 无记录宽松回退 sys_user.node_id 默认节点。
 */
public interface SysUserNodeService extends IService<SysUserNode> {

    /** 查询用户的节点授权记录 */
    List<SysUserNode> listByUser(Long userId);

    /**
     * 查询用户可访问的节点 ID 集合。
     * admin 返回 null 表示全部节点(不做集合限制); 普通用户返回授权/回退后的 ID 列表(可能为空)。
     */
    List<Long> listAuthorizedNodeIds(Long userId);

    /** 全量覆盖分配用户可访问节点 */
    void assignUserNodes(Long userId, List<Long> nodeIds);

    /** 判断用户是否可访问指定节点(admin 恒 true; 0=全部仅 admin) */
    boolean isNodeAuthorized(Long userId, Long nodeId);

    /** 从全部启用节点中过滤出当前用户可访问的节点(供节点切换器/下拉) */
    List<SysNode> filterAccessibleNodes(Long userId, List<SysNode> all);
}
