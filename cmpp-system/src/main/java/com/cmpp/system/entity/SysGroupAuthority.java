package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户组权限路径规则(保真旧库 cmpp_authority)。
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 旧系统: 组(cmpp_group) 直接挂权限路径规则, 用户经 cmpp_user_group 多组聚合;
 * 新系统: 功能级权限走 sys_role/sys_menu RBAC, 本表保真旧"路径正则 + 操作位掩码 +
 * 授权/排除"数据级规则, 供 migration/authority 迁移与 LegacyAuthorityEvaluator 双跑校验。
 * </p>
 * <ul>
 *   <li>authType: 0=排除(拒绝优先), 1=授权(允许)</li>
 *   <li>permission: 位掩码 1查看 / 2添加 / 4修改 / 8删除 / 16发布</li>
 *   <li>powerpath: 正则表达式, 旧 SecurityManager 使用 Pattern.matches 全匹配</li>
 * </ul>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_group_authority")
public class SysGroupAuthority extends BaseEntity {

    /** 新系统用户组 ID(sys_user_group.id) */
    private Long groupId;

    /** 旧 cmpp_group.id(迁移溯源) */
    private Integer legacyGroupId;

    /** 旧 cmpp_authority.id(迁移幂等键) */
    private Integer legacyId;

    /** 类型: 0 排除(拒绝优先) 1 授权(允许) */
    private Integer authType;

    /** 操作位掩码: 1查看 2添加 4修改 8删除 16发布 */
    private Integer permission;

    /** 权限项中文描述(查看,添加,修改,删除,发布) */
    private String permissionString;

    /** 权限校验正则(旧 powerpath) */
    private String powerpath;

    /** 来源: legacy 旧库迁移 / manual 手工新增 */
    private String source;

    /** 迁移批次号 */
    private String batchId;
}
