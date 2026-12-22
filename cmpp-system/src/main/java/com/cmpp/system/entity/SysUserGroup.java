package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户组(对应旧库 cmpp_group)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 旧系统用户组承载 cmpp_authority 权限(groupid + powerpath 正则 + 位掩码);
 * 新系统权限统一走 sys_role/sys_menu RBAC, 用户组保留为组织/业务分组与成员归集,
 * 并可作为数据范围(data_scope)与节点授权的组织维度。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user_group")
public class SysUserGroup extends BaseEntity {

    /** 旧 cmpp_group.id(迁移幂等) */
    private Long oldId;
    /** 组编码(如 dev/admin/ops) */
    private String groupCode;
    /** 组名称(对齐旧 groupName) */
    private String groupName;
    /** 备注 */
    private String remark;
    /** 状态: 0 正常 1 停用 */
    private Integer status;
}
