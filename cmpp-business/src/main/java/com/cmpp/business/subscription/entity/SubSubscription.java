package com.cmpp.business.subscription.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 数据订阅-订阅(对应旧库 cmpp_source_subscribe)。
 * <p>状态枚举严格对齐旧 SourceSubscribe.SubscribeStatus:
 * 0 NORMAL 正常 / 1 CHECKING 待审核 / 2 STOP 停止 / 3 SCRIPT_ERROR 脚本错误 /
 * 4 PUSH_ERROR 推送错误 / 5 ERROR_STOP 连续失败自动中止。</p>
 * <p>旧系统订阅脚本存 ScriptService(type=subscribe, bizId=sourceId+subscribeId),
 * 新系统直接内联 script_content; 旧 OSCache 运行态统计由 sub_push_log 聚合替代。</p>
 *
 * @author licx 2026-12 全新重构
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sub_subscription")
public class SubSubscription extends BaseEntity {

    /** 旧库 cmpp_source_subscribe.id(迁移幂等键) */
    private Long oldId;
    /** 所属数据源 ID */
    private Long sourceId;
    /** 旧数据源 ID */
    private Integer oldSourceId;
    /** 订阅名称 */
    private String name;
    /** 回调地址(http/https; dyn:// 动态前端阶段10接入) */
    private String callBackUrl;
    /** 回调方法: get/post */
    private String method;
    /** 推送字段 JSON 数组(脚本未返回 fields 时兜底) */
    private String fieldList;
    /** 订阅时间(旧 subscribeDate 秒级转换) */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime subscribeDate;
    /** 最后成功推送时间(旧 lastPushDate) */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastPushDate;
    /** 状态: 0正常 1待审核 2停止 3脚本错误 4推送错误 5错误中止 */
    private Integer status;
    /** 创建人名称(旧 creator) */
    private String creator;
    /** 订阅过滤脚本(Rhino JS, 约定返回 {"push":true,"fields":["id","title"]}) */
    private String scriptContent;
    /** 动态前端 ID 逗号分隔(旧 dynIds, 阶段10 DynamicConfig 接入) */
    private String dynIds;
    /** 推送失败重试次数(旧 cmpp.subscribe.retry.count) */
    private Integer retryCount;
    /** 来源: manual/legacy */
    private String source;
}
