package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 工作流插件运行时状态实体 (表 wf_plugin_status)
 * <p>
 * 开发者: licx 2026-12 阶段14d 全新重构。
 * 对齐旧系统 {@code com.ifeng.cmpp.workflow.model.PluginStatus} 与
 * {@code PluginStatusInfo}(pluginStartDate/pluginEndDate/status/cfgCode),
 * 状态码: 1 运行中 / 2 异常 / 3 正常终止 / 4 挂起。
 * 新系统在 Flowable 服务任务脚本插件({@code WfScriptPluginDelegate})执行时写入,
 * 供"插件运行状态"页与实例详情审计展示。
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_plugin_status")
public class WfPluginStatus extends BaseEntity {

    /** Flowable 流程实例 ID(旧 processContext.id) */
    private String processInstanceId;

    /** Flowable 流程定义 ID */
    private String processDefId;

    /** 业务键(如 form_data.id / content.id / articleId) */
    private String businessKey;

    /** 所属节点 ID(类租户隔离, 旧 nodeId) */
    private Long nodeId;

    /** 插件所在 BPMN 活动 ID(旧 activityName) */
    private String activityId;

    /** 插件定义 ID/编码(旧 pluginName / pluginDefId) */
    private String pluginDefId;

    /** 插件类型: script-condition / script-switch / script-task */
    private String pluginCode;

    /** 执行的脚本编码/ID 列表(旧 ids, 逗号分隔) */
    private String scriptCodes;

    /** 状态: 1 运行中 / 2 异常 / 3 正常终止 / 4 挂起(对齐旧 PluginStatus) */
    private Integer status;

    /** 脚本条件返回值(CONDITION: true/false; SWITCH: 分支 key) */
    private String resultValue;

    /** 异常信息(旧 doExceptionAlarm 摘要) */
    private String errorMessage;

    /** 执行耗时毫秒 */
    private Long costMs;

    /** 插件开始时间(旧 pluginStartTime) */
    private LocalDateTime pluginStartTime;

    /** 插件结束时间(旧 pluginEndTime) */
    private LocalDateTime pluginEndTime;
}
