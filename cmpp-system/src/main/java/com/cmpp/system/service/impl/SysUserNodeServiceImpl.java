package com.cmpp.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.SysNode;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.entity.SysUserNode;
import com.cmpp.system.mapper.SysNodeMapper;
import com.cmpp.system.mapper.SysUserMapper;
import com.cmpp.system.mapper.SysUserNodeMapper;
import com.cmpp.system.service.SysUserNodeService;
import com.cmpp.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 用户-节点授权服务实现
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Service
@RequiredArgsConstructor
public class SysUserNodeServiceImpl extends ServiceImpl<SysUserNodeMapper, SysUserNode>
        implements SysUserNodeService {

    private final SysUserMapper userMapper;
    private final SysNodeMapper nodeMapper;
    private final SysUserService userService;

    @Override
    public List<SysUserNode> listByUser(Long userId) {
        return this.list(new LambdaQueryWrapper<SysUserNode>()
                .eq(SysUserNode::getUserId, userId).orderByAsc(SysUserNode::getId));
    }

    @Override
    public List<Long> listAuthorizedNodeIds(Long userId) {
        if (isAdmin(userId)) {
            return null;
        }
        List<SysUserNode> records = this.list(new LambdaQueryWrapper<SysUserNode>()
                .eq(SysUserNode::getUserId, userId));
        if (!records.isEmpty()) {
            // 显式授权: 严格按记录
            return records.stream().map(SysUserNode::getNodeId).distinct().toList();
        }
        // 无授权记录: 宽松回退到用户默认节点(迁移期兼容旧系统显式 nodeId 访问)
        SysUser user = userMapper.selectById(userId);
        if (user != null && user.getNodeId() != null
                && !CommonConstants.NODE_ID_ALL.equals(user.getNodeId())) {
            return List.of(user.getNodeId());
        }
        return List.of();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignUserNodes(Long userId, List<Long> nodeIds) {
        if (userMapper.selectById(userId) == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户不存在");
        }
        this.remove(new LambdaQueryWrapper<SysUserNode>().eq(SysUserNode::getUserId, userId));
        if (nodeIds == null || nodeIds.isEmpty()) {
            return;
        }
        List<Long> distinct = nodeIds.stream().filter(Objects::nonNull).distinct().toList();
        for (Long nodeId : distinct) {
            SysNode node = nodeMapper.selectById(nodeId);
            SysUserNode un = new SysUserNode();
            un.setUserId(userId);
            un.setNodeId(nodeId);
            un.setNodeCode(node != null ? node.getNodeCode() : null);
            un.setAuthType(1);
            this.save(un);
        }
    }

    @Override
    public boolean isNodeAuthorized(Long userId, Long nodeId) {
        if (nodeId == null) {
            return false;
        }
        if (isAdmin(userId)) {
            return true;
        }
        if (CommonConstants.NODE_ID_ALL.equals(nodeId)) {
            // 全部节点视角仅 admin
            return false;
        }
        // 显式授权命中
        Long hit = this.count(new LambdaQueryWrapper<SysUserNode>()
                .eq(SysUserNode::getUserId, userId)
                .eq(SysUserNode::getNodeId, nodeId));
        if (hit != null && hit > 0) {
            return true;
        }
        // 有任意授权记录则严格模式, 不再回退
        Long total = this.count(new LambdaQueryWrapper<SysUserNode>()
                .eq(SysUserNode::getUserId, userId));
        if (total != null && total > 0) {
            return false;
        }
        // 无授权记录: 宽松回退默认节点
        SysUser user = userMapper.selectById(userId);
        return user != null && nodeId.equals(user.getNodeId());
    }

    @Override
    public List<SysNode> filterAccessibleNodes(Long userId, List<SysNode> all) {
        if (all == null) {
            return new ArrayList<>();
        }
        if (isAdmin(userId)) {
            return all;
        }
        List<Long> ids = listAuthorizedNodeIds(userId);
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        return all.stream().filter(n -> ids.contains(n.getId())).toList();
    }

    private boolean isAdmin(Long userId) {
        try {
            List<String> roles = userService.listRoleCodes(userId);
            return roles != null && roles.contains(CommonConstants.ROLE_ADMIN);
        } catch (Exception e) {
            return false;
        }
    }
}
