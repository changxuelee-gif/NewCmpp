package com.cmpp.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.system.entity.SysUserGroup;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户组 Mapper(对齐旧 cmpp_group)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Mapper
public interface SysUserGroupMapper extends BaseMapper<SysUserGroup> {
}
