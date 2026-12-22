package com.cmpp.business.subscription.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据订阅-推送审计日志。
 * <p>替代旧 SourceSubscribeInfo 的 OSCache 内存计数(pushErrCount/scriptErrCount/totalCount/
 * lastPushErrCount/lastScriptErrCount/lastId/lastErrInfo), 持久化后重启不丢、可分页追溯。</p>
 * <p>不继承 BaseEntity: 日志只追加, 无更新/逻辑删除与审计更新列。</p>
 *
 * @author licx 2026-12 全新重构
 */
@Data
@TableName("sub_push_log")
public class SubPushLog implements Serializable {

    /** 雪花主键 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 订阅 ID */
    private Long subscriptionId;
    /** 数据源 ID */
    private Long sourceId;
    /** 表单定义 ID */
    private Long formId;
    /** 表单数据主键(form_data.id / bizKey) */
    private String recordId;
    /** 触发方式: AUTO 表单提交 / MANUAL 手动测试 / REPLAY 数据回放 / TEST 调试 */
    private String triggerType;
    /** 实际请求 URL */
    private String requestUrl;
    /** 请求方法 */
    private String requestMethod;
    /** 请求参数(JSON) */
    private String requestParams;
    /** HTTP 响应状态码 */
    private Integer responseStatus;
    /** 响应体(截断) */
    private String responseBody;
    /** 耗时毫秒 */
    private Long costMs;
    /** 结果: SUCCESS / FAIL / SCRIPT_ERROR */
    private String status;
    /** 错误信息 */
    private String errorMessage;
    /** 推送时间 */
    @TableField(fill = FieldFill.INSERT)
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
