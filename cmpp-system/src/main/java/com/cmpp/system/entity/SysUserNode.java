package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户-节点授权(新系统安全增强层; 旧系统无独立授权表)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 语义(兼容旧系统显式 nodeId 宽松访问):
 * 1) admin 角色拥有全部节点, 不依赖本表;
 * 2) 普通用户在本表存在授权记录时, 仅可访问记录内节点(严格模式);
 * 3) 普通用户在本表无任何记录时, 宽松回退到 sys_user.node_id 默认节点(迁移期平滑兼容)。
 * </p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user_node")
public class SysUserNode extends BaseEntity {

    /** 用户 ID */
    private Long userId;
    /** 授权节点 ID(sys_node.id 雪花) */
    private Long nodeId;
    /** 节点旧编码冗余(如 19001) */
    private String nodeCode;
    /** 授权类型: 1 可访问 2 可管理(预留) */
    private Integer authType;
    /** 备注 */
    private String remark;
}
