package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户组-成员关联(对应旧库 cmpp_user_group)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user_group_member")
public class SysUserGroupMember extends BaseEntity {

    /** 用户组 ID */
    private Long groupId;
    /** 用户 ID */
    private Long userId;
}
