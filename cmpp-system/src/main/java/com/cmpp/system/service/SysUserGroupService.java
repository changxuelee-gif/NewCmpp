package com.cmpp.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.cmpp.common.result.PageResult;
import com.cmpp.system.entity.SysUserGroup;

import java.util.List;
import java.util.Map;

/**
 * 用户组服务(对齐旧 cmpp_group / cmpp_user_group)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public interface SysUserGroupService extends IService<SysUserGroup> {

    /** 分页查询用户组(关键字匹配组名/编码) */
    PageResult<SysUserGroup> pageGroups(long pageNum, long pageSize, String keyword);

    /** 全部启用组(下拉用) */
    List<SysUserGroup> listEnabled();

    /** 新增用户组(groupCode 可选但唯一) */
    void createGroup(SysUserGroup group);

    /** 更新用户组 */
    void updateGroup(SysUserGroup group);

    /** 删除用户组并清理成员关联 */
    void deleteGroup(Long id);

    /** 查询组成员用户 ID 集合 */
    List<Long> listMemberUserIds(Long groupId);

    /** 全量覆盖分配组成员 */
    void assignMembers(Long groupId, List<Long> userIds);

    /** 查询用户所属用户组 ID 集合 */
    List<Long> listUserGroupIds(Long userId);

    /**
     * 旧 cmpp_group / cmpp_user_group 幂等导入。
     * body: { groups:[{oldId,groupName,remark,groupCode}], members:[{oldUserId,username,oldGroupId}] }
     * 旧 userId 为旧库自增主键, 新库 sys_user 为雪花, 成员按 username 匹配新用户, 匹配不上计入 skipped。
     */
    Map<String, Object> importLegacy(Map<String, Object> body);
}
