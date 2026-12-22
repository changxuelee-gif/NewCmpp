package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色(对应旧库 cmpp_role)
 * <p>
 * 开发者: licx 2026-12 全新重构
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends BaseEntity {

    /** 所属节点 ID, 0 表示全局角色 */
    private Long nodeId;
    /** 角色编码, 如 admin / editor / auditor */
    private String roleCode;
    /** 角色名称 */
    private String roleName;
    /** 数据范围: 1 全部 2 本节点 3 本人(阶段2 落地行级过滤) */
    private Integer dataScope;
    /** 状态: 0 正常 1 停用 */
    private Integer status;
    /** 备注 */
    private String remark;
}
