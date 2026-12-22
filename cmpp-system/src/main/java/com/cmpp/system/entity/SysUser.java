package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 系统用户(对应旧库 cmpp_user, 阶段1 新表 sys_user)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 旧库密码为 16 位历史哈希(32 位大写 MD5 截取前 16 位), 迁移期采用「旧哈希兼容校验 + 登录成功升级 BCrypt」策略(见总体方案 6.4)。
 * 新系统统一使用 BCrypt 强哈希。
 * 阶段9b-6b-2c: 新增 legacyId 记录旧 cmpp_user.id 用于迁移幂等与溯源。
 * </p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    /** 旧 cmpp_user.id(阶段9b-6b-2c 迁移溯源; 种子/admin 为 null) */
    private Long legacyId;
    /** 所属频道节点 ID(对应旧 cmpp_node, 多频道行级隔离 ADR-08); 旧 cmpp_user 无 node_id, 迁移用户可为空, 节点授权走 sys_user_node */
    private Long nodeId;
    /** 登录账号(唯一) */
    private String username;
    /** 密码(BCrypt; 迁移期可能为旧 16 位 MD5 哈希, 登录成功后升级); 仅允许写入, 永不回传前端 */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;
    /** 姓名/昵称 */
    private String cnName;
    /** 邮箱 */
    private String email;
    /** 手机号 */
    private String phone;
    /** 头像 URL */
    private String avatar;
    /** 状态: 0 正常 1 停用(与旧 cmpp_user.state 语义一致) */
    private Integer status;
    /** 最近登录时间 */
    private LocalDateTime lastLoginTime;
    /** 最近登录 IP */
    private String lastLoginIp;
    /** 备注(迁移用户用于留存旧部门/sAMAccountName/停用时间等溯源信息) */
    private String remark;
}
