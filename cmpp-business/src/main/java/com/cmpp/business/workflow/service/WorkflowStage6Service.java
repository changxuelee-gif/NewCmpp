package com.cmpp.business.workflow.service;

import com.cmpp.business.workflow.entity.WfLegacyArchive;
import com.cmpp.business.workflow.entity.WfLegacyProcessDef;
import com.cmpp.business.workflow.entity.WfLegacyScheduleTask;
import com.cmpp.business.workflow.entity.WfLegacySystemTask;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 工作流阶段6 扩展服务: 旧工作流历史迁移 + 定义生命周期 + 绑定表单发起
 * <p>
 * 开发者: licx 2026-12 全新重构
 *
 * @author licx
 */
public interface WorkflowStage6Service {

    /** 导入旧 cmpp_wf_process_def(归档 + 可选部署迁移后的 BPMN) */
    Map<String, Object> importLegacyDefs(boolean deploy, List<Map<String, Object>> items);

    /** 导入旧 cmpp_task 定时调度任务归档 */
    Map<String, Object> importScheduleTasks(List<Map<String, Object>> items);

    /** 导入旧 cmpp_systask 后台异步任务归档 */
    Map<String, Object> importSystemTasks(List<Map<String, Object>> items);

    /** 通用 JSON 归档(活动/插件/插件状态/流程上下文) */
    Map<String, Object> importArchives(List<Map<String, Object>> items);

    PageResult<WfLegacyProcessDef> pageLegacyDefs(long pageNum, long pageSize, String keyword, Integer status);

    PageResult<WfLegacyScheduleTask> pageScheduleTasks(long pageNum, long pageSize, String keyword, Integer status);

    PageResult<WfLegacySystemTask> pageSystemTasks(long pageNum, long pageSize, String keyword, Integer status);

    PageResult<WfLegacyArchive> pageArchives(String legacyTable, long pageNum, long pageSize);

    /** 停用流程定义(挂起, 可选级联挂起实例) */
    WfProcessExt suspendDefinition(String processKey);

    /** 启用流程定义(激活) */
    WfProcessExt activateDefinition(String processKey);

    /** 删除流程部署(级联删除实例需显式 cascade) */
    void deleteDefinition(String processDefinitionId, boolean cascade);

    /** 按表单数据发起绑定流程, 返回流程实例 ID */
    String startByFormData(Long formDataId, String title);

    /** 实例详情增强: 附带绑定表单定义与表单数据 */
    Map<String, Object> instanceDetailWithForm(String processInstanceId);
}
