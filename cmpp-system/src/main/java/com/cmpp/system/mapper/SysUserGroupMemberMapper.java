package com.cmpp.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.system.entity.SysUserGroupMember;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户组-成员 Mapper(对齐旧 cmpp_user_group)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Mapper
public interface SysUserGroupMemberMapper extends BaseMapper<SysUserGroupMember> {
}
