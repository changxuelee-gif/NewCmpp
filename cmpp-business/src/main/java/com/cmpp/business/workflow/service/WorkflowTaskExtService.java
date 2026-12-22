package com.cmpp.business.workflow.service;

import com.cmpp.business.workflow.entity.WfEventLog;

import java.util.List;
import java.util.Map;

/**
 * 工作流任务运行时增强服务 (阶段6)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 在阶段2 单人 assignee 审批闭环基础上, 补齐:
 * 候选组/候选人待办、认领/取消认领、转办、委派/归还、会签多实例进度、运行时事件查询。
 *
 * @author licx
 */
public interface WorkflowTaskExtService {

    /** 增强待办: 当前用户 assignee + 候选用户 + 候选组(角色), 合并去重, 附带可认领标记与会签进度 */
    List<Map<String, Object>> todoEnhanced();

    /** 认领候选任务(assignee 为空 -> 当前用户) */
    void claim(String taskId);

    /** 取消认领(释放回候选池) */
    void unclaim(String taskId);

    /** 转办: 任务所有权转移给目标用户 */
    Map<String, Object> transfer(String taskId, String targetUserId, String comment);

    /** 委派: 临时交给目标用户办理, 办理后可 resolve 归还 */
    Map<String, Object> delegate(String taskId, String targetUserId, String comment);

    /** 委派归还: 被委派人办理完成后归还委托人 */
    void resolve(String taskId, String comment);

    /** 流程实例/任务的运行时事件日志 */
    List<WfEventLog> events(String processInstanceId, String taskId);
}
