package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志(对应 sys_oper_log)
 * <p>开发者: licx 2026-12 全新重构; 由 @OperLog AOP 切面写入</p>
 */
@Data
@TableName("sys_oper_log")
public class SysOperLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 模块标题 */
    private String title;
    /** 业务类型 */
    private String businessType;
    /** 调用方法 */
    private String method;
    /** HTTP 方法 */
    private String requestMethod;
    /** 请求 URI */
    private String requestUrl;
    /** 请求参数 JSON */
    private String requestParam;
    /** 操作人 ID */
    private Long operUserId;
    /** 操作人账号 */
    private String operName;
    /** 操作 IP */
    private String operIp;
    /** 0 成功 1 失败 */
    private Integer status;
    /** 异常信息 */
    private String errorMsg;
    /** 耗时毫秒 */
    private Long costTime;
    /** 操作时间 */
    private LocalDateTime operTime;
}
