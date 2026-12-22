package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 登录日志(对应 sys_login_log)
 * <p>开发者: licx 2026-12 全新重构; 登录成功/失败均记录</p>
 */
@Data
@TableName("sys_login_log")
public class SysLoginLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 登录账号 */
    private String username;
    /** 登录成功后的用户 ID */
    private Long userId;
    /** 登录 IP */
    private String ip;
    /** IP 归属地(预留) */
    private String location;
    /** 浏览器 */
    private String browser;
    /** 操作系统 */
    private String os;
    /** 0 成功 1 失败 */
    private Integer status;
    /** 提示信息 */
    private String msg;
    /** 登录时间 */
    private LocalDateTime loginTime;
}
