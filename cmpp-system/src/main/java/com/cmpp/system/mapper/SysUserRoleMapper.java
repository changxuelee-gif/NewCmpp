package com.cmpp.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.system.entity.SysUserRole;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户-角色关联 Mapper
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {
}
