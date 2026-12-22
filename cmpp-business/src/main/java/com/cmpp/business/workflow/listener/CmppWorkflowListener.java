package com.cmpp.business.workflow.listener;

import com.cmpp.business.workflow.entity.WfEventLog;
import com.cmpp.business.workflow.mapper.WfEventLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.flowable.engine.delegate.TaskListener;
import org.flowable.task.service.delegate.DelegateTask;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * CMPP 通用工作流监听器 (阶段6)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 设计器在用户任务/执行节点配置:
 * <pre>
 *   flowable:taskListener event="create" delegateExpression="${cmppWorkflowListener}"
 *   flowable:executionListener event="start" delegateExpression="${cmppWorkflowListener}"
 * </pre>
 * 运行时 Flowable 回调本 Bean, 把事件写入 wf_event_log 供审批时间线/审计展示。
 * 监听器内部异常只记录日志、不向上抛出, 避免监听器故障阻断主流程(可商用稳健性);
 * 如需强一致业务回调(如审批后回写), 应使用独立 JavaDelegate 并在事务内处理。
 *
 * @author licx
 */
@Slf4j
@Component("cmppWorkflowListener")
@RequiredArgsConstructor
public class CmppWorkflowListener implements TaskListener, ExecutionListener {

    private final WfEventLogMapper eventLogMapper;

    /** 任务监听器: create / assignment / complete / delete */
    @Override
    public void notify(DelegateTask delegateTask) {
        try {
            WfEventLog e = new WfEventLog();
            e.setProcessInstanceId(delegateTask.getProcessInstanceId());
            e.setTaskId(delegateTask.getId());
            e.setTaskName(delegateTask.getName());
            e.setEventType("LISTENER:" + delegateTask.getEventName());
            e.setOperatorId(delegateTask.getAssignee());
            e.setDetail("taskListener event=" + delegateTask.getEventName()
                    + " nodeKey=" + delegateTask.getTaskDefinitionKey()
                    + " assignee=" + delegateTask.getAssignee());
            e.setCreateTime(LocalDateTime.now());
            eventLogMapper.insert(e);
        } catch (Exception ex) {
            log.warn("[工作流监听器] 任务事件落库失败 taskId={}: {}", delegateTask.getId(), ex.getMessage());
        }
    }

    /** 执行监听器: start / end / take */
    @Override
    public void notify(DelegateExecution execution) {
        try {
            WfEventLog e = new WfEventLog();
            e.setProcessInstanceId(execution.getProcessInstanceId());
            e.setTaskName(execution.getCurrentActivityId());
            e.setEventType("LISTENER:" + execution.getEventName());
            e.setDetail("executionListener event=" + execution.getEventName()
                    + " activityId=" + execution.getCurrentActivityId());
            e.setCreateTime(LocalDateTime.now());
            eventLogMapper.insert(e);
        } catch (Exception ex) {
            log.warn("[工作流监听器] 执行事件落库失败 piId={}: {}", execution.getProcessInstanceId(), ex.getMessage());
        }
    }
}
