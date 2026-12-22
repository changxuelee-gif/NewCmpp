package com.cmpp.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.SysGroupAuthority;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.entity.SysUserGroup;
import com.cmpp.system.entity.SysUserGroupMember;
import com.cmpp.system.mapper.SysGroupAuthorityMapper;
import com.cmpp.system.mapper.SysUserGroupMapper;
import com.cmpp.system.mapper.SysUserGroupMemberMapper;
import com.cmpp.system.mapper.SysUserMapper;
import com.cmpp.system.service.SysUserGroupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户组服务实现(对齐旧 cmpp_group / cmpp_user_group)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserGroupServiceImpl extends ServiceImpl<SysUserGroupMapper, SysUserGroup>
        implements SysUserGroupService {

    private final SysUserGroupMemberMapper memberMapper;
    private final SysUserMapper userMapper;
    /** 阶段13a: 删除用户组时级联清理旧 cmpp_authority 权限规则(对齐旧 removeGroup) */
    private final SysGroupAuthorityMapper groupAuthorityMapper;

    @Override
    public PageResult<SysUserGroup> pageGroups(long pageNum, long pageSize, String keyword) {
        Page<SysUserGroup> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysUserGroup> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(SysUserGroup::getGroupName, keyword)
                    .or().like(SysUserGroup::getGroupCode, keyword));
        }
        qw.orderByAsc(SysUserGroup::getId);
        this.page(page, qw);
        return PageResult.of(page);
    }

    @Override
    public List<SysUserGroup> listEnabled() {
        return this.list(new LambdaQueryWrapper<SysUserGroup>()
                .eq(SysUserGroup::getStatus, 0).orderByAsc(SysUserGroup::getId));
    }

    @Override
    public void createGroup(SysUserGroup group) {
        if (group.getGroupName() == null || group.getGroupName().isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "组名称不能为空");
        }
        validateCodeUnique(group.getGroupCode(), null);
        if (group.getStatus() == null) {
            group.setStatus(0);
        }
        this.save(group);
    }

    @Override
    public void updateGroup(SysUserGroup group) {
        if (group.getId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户组 ID 不能为空");
        }
        validateCodeUnique(group.getGroupCode(), group.getId());
        this.updateById(group);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteGroup(Long id) {
        this.removeById(id);
        memberMapper.delete(new LambdaQueryWrapper<SysUserGroupMember>()
                .eq(SysUserGroupMember::getGroupId, id));
        // 对齐旧 AuthorityAction.removeGroup: 删组同时删除该组的 cmpp_authority 权限规则
        groupAuthorityMapper.delete(new LambdaQueryWrapper<SysGroupAuthority>()
                .eq(SysGroupAuthority::getGroupId, id));
    }

    @Override
    public List<Long> listMemberUserIds(Long groupId) {
        return memberMapper.selectList(new LambdaQueryWrapper<SysUserGroupMember>()
                        .eq(SysUserGroupMember::getGroupId, groupId))
                .stream().map(SysUserGroupMember::getUserId).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignMembers(Long groupId, List<Long> userIds) {
        if (this.getById(groupId) == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户组不存在");
        }
        // 全量覆盖: 先逻辑删除旧成员, 再批量写入(关联表无唯一约束, 重复分配不冲突)
        memberMapper.delete(new LambdaQueryWrapper<SysUserGroupMember>()
                .eq(SysUserGroupMember::getGroupId, groupId));
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        List<Long> distinct = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        for (Long userId : distinct) {
            SysUserGroupMember m = new SysUserGroupMember();
            m.setGroupId(groupId);
            m.setUserId(userId);
            memberMapper.insert(m);
        }
    }

    @Override
    public List<Long> listUserGroupIds(Long userId) {
        return memberMapper.selectList(new LambdaQueryWrapper<SysUserGroupMember>()
                        .eq(SysUserGroupMember::getUserId, userId))
                .stream().map(SysUserGroupMember::getGroupId).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLegacy(Map<String, Object> body) {
        int groupCreated = 0, groupUpdated = 0, memberCreated = 0, memberSkipped = 0;
        List<String> errors = new ArrayList<>();
        Map<Long, Long> oldGroupIdToNew = new HashMap<>();

        // 1) 迁移用户组(按 old_id 幂等)
        Object groupsRaw = body == null ? null : body.get("groups");
        if (groupsRaw instanceof List<?> groups) {
            for (Object o : groups) {
                if (!(o instanceof Map<?, ?> g)) {
                    continue;
                }
                // 兼容导出 JSON 的 oldId 或旧库列名 id(导出脚本已规范为 oldId, 此处兼容历史文件)
                Long oldId = toLong(g.get("oldId"));
                if (oldId == null) {
                    oldId = toLong(g.get("id"));
                }
                String name = str(g.get("groupName"));
                if (oldId == null || name == null || name.isBlank()) {
                    errors.add("用户组缺少 oldId/groupName: " + g);
                    continue;
                }
                SysUserGroup exist = this.getOne(new LambdaQueryWrapper<SysUserGroup>()
                        .eq(SysUserGroup::getOldId, oldId).last("limit 1"));
                if (exist == null) {
                    // 兜底合并: 按组名匹配 DataInitRunner 种子组/手工同名组, 回填 old_id, 避免重复建组
                    exist = this.getOne(new LambdaQueryWrapper<SysUserGroup>()
                            .eq(SysUserGroup::getGroupName, name).last("limit 1"));
                    if (exist != null) {
                        exist.setOldId(oldId);
                        String incomingCode = str(g.get("groupCode"));
                        if (incomingCode != null && !incomingCode.isBlank()) {
                            exist.setGroupCode(incomingCode);
                        }
                    }
                }
                if (exist == null) {
                    SysUserGroup ng = new SysUserGroup();
                    ng.setOldId(oldId);
                    ng.setGroupName(name);
                    ng.setGroupCode(str(g.get("groupCode")) != null && !str(g.get("groupCode")).isBlank()
                            ? str(g.get("groupCode")) : "legacy_" + oldId);
                    ng.setRemark(str(g.get("remark")));
                    ng.setStatus(0);
                    this.save(ng);
                    oldGroupIdToNew.put(oldId, ng.getId());
                    groupCreated++;
                } else {
                    exist.setGroupName(name);
                    if (str(g.get("remark")) != null) {
                        exist.setRemark(str(g.get("remark")));
                    }
                    this.updateById(exist);
                    oldGroupIdToNew.put(oldId, exist.getId());
                    groupUpdated++;
                }
            }
        }

        // 2) 迁移成员(旧 userId 为旧自增主键, 按 username 匹配新 sys_user)
        Object membersRaw = body == null ? null : body.get("members");
        if (membersRaw instanceof List<?> members) {
            for (Object o : members) {
                if (!(o instanceof Map<?, ?> m)) {
                    continue;
                }
                Long oldGroupId = toLong(m.get("oldGroupId"));
                Long newGroupId = oldGroupId == null ? null : oldGroupIdToNew.get(oldGroupId);
                String username = str(m.get("username"));
                if (newGroupId == null) {
                    memberSkipped++;
                    continue;
                }
                if (username == null || username.isBlank()) {
                    memberSkipped++;
                    continue;
                }
                SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getUsername, username).last("limit 1"));
                if (user == null) {
                    memberSkipped++;
                    continue;
                }
                Long exists = memberMapper.selectCount(new LambdaQueryWrapper<SysUserGroupMember>()
                        .eq(SysUserGroupMember::getGroupId, newGroupId)
                        .eq(SysUserGroupMember::getUserId, user.getId()));
                if (exists != null && exists > 0) {
                    memberSkipped++;
                    continue;
                }
                SysUserGroupMember um = new SysUserGroupMember();
                um.setGroupId(newGroupId);
                um.setUserId(user.getId());
                memberMapper.insert(um);
                memberCreated++;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("groupCreated", groupCreated);
        result.put("groupUpdated", groupUpdated);
        result.put("memberCreated", memberCreated);
        result.put("memberSkipped", memberSkipped);
        result.put("errors", errors);
        return result;
    }

    /** groupCode 非空时校验未删除记录唯一(排除自身) */
    private void validateCodeUnique(String code, Long excludeId) {
        if (code == null || code.isBlank()) {
            return;
        }
        LambdaQueryWrapper<SysUserGroup> qw = new LambdaQueryWrapper<SysUserGroup>()
                .eq(SysUserGroup::getGroupCode, code);
        if (excludeId != null) {
            qw.ne(SysUserGroup::getId, excludeId);
        }
        if (this.count(qw) > 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "组编码已存在: " + code);
        }
    }

    private Long toLong(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
