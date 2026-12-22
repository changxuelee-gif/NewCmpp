package com.cmpp.system.dto;

import com.cmpp.system.entity.SysUser;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 用户新增/更新入参: 在用户实体基础上携带角色 ID 集合
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserSaveDTO extends SysUser {

    /** 绑定的角色 ID 列表 */
    private List<Long> roleIds;
}
