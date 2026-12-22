package com.cmpp.business.openapi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 开放接口调用审计日志(阶段 9b-3 商用增强)。
 * <p>旧库无独立接口调用日志表(旧后台"查看日志"跳转脚本调试日志, 新系统由 scr_script_exec_log 承接);
 * 本表面向开放接口运行时访问审计: 调用方 IP/UA/方法/URI/参数摘要/状态码/耗时/错误/登录用户。</p>
 *
 * @author licx
 */
@Data
@TableName("open_api_call_log")
public class OpenApiCallLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 调用的 open_interface.id */
    private Long interfaceId;

    /** 旧接口 ID(溯源) */
    private Long oldInterfaceId;

    /** 节点 ID */
    private Long nodeId;

    private String callerIp;

    private String userAgent;

    private String requestMethod;

    private String requestUri;

    /** 请求参数/Body 摘要 */
    private String requestParams;

    private Integer responseStatus;

    private Long costMs;

    /** SUCCESS / FAIL */
    private String status;

    private String errorMessage;

    private Long callerUserId;

    private String callerName;

    /** 调用方 AppKey(阶段14a 签名增强) */
    private String appKey;

    /** 签名校验结果: PASS / FAIL / SKIP */
    private String signResult;

    /** 命中的字段适配器 ID(阶段14a) */
    private Long adapterId;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
