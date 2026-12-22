import request from '@/utils/request'

// 审核工作流 (阶段2, Flowable 7) 开发者: licx 2026-12

// ---------- 流程定义 ----------
export const wfDefinitionPage = (params: Record<string, unknown>) =>
  request.get('/workflow/definitions/page', { params })
export const wfDefinitionList = () => request.get('/workflow/definitions')
export const wfDeploy = (data: { name: string; key: string; xml: string }) =>
  request.post('/workflow/definitions/deploy', data)
// 读取流程定义 BPMN XML(设计器回显), processDefinitionId 形如 employee_approval:1:xxx
export const wfDefinitionXml = (processDefinitionId: string) =>
  request.get(`/workflow/definitions/${encodeURIComponent(processDefinitionId)}/xml`)
// 版本历史(按 key 查全部版本)
export const wfDefinitionVersions = (key: string) =>
  request.get(`/workflow/definitions/${encodeURIComponent(key)}/versions`)
// 回滚到指定版本(旧 XML 重新部署为最新版)
export const wfRollbackVersion = (key: string, version: number) =>
  request.post(`/workflow/definitions/${encodeURIComponent(key)}/rollback/${version}`)
// 绑定表单/节点到流程定义
export const wfBindForm = (key: string, data: { formId?: number | string; nodeId?: number | string }) =>
  request.put(`/workflow/definitions/${encodeURIComponent(key)}/binding`, data)

// ---------- 流程实例 ----------
export const wfStartInstance = (data: Record<string, unknown>) =>
  request.post('/workflow/instances/start', data)
export const wfInstancePage = (params: Record<string, unknown>) =>
  request.get('/workflow/instances/page', { params })
export const wfInstanceDetail = (id: string) => request.get(`/workflow/instances/${id}`)
export const wfTerminateInstance = (id: string, reason?: string) =>
  request.post(`/workflow/instances/${id}/terminate`, { reason })
// 阶段14c: 实例级挂起/恢复/重试(含可选活动回退跳转)
export const wfSuspendInstance = (id: string, reason?: string) =>
  request.post(`/workflow/instances/${id}/suspend`, { reason })
export const wfActivateInstance = (id: string, reason?: string) =>
  request.post(`/workflow/instances/${id}/activate`, { reason })
export const wfRetryInstance = (id: string, data: { targetActivityId?: string; comment?: string }) =>
  request.post(`/workflow/instances/${id}/retry`, data)
export const wfInstanceRecords = (id: string) => request.get(`/workflow/instances/${id}/records`)

// ---------- 任务 ----------
export const wfTodoTasks = () => request.get('/workflow/tasks/todo')
export const wfDoneTasks = () => request.get('/workflow/tasks/done')
export const wfCompleteTask = (taskId: string, data: { approved: boolean; comment?: string; variables?: Record<string, unknown> }) =>
  request.post(`/workflow/tasks/${taskId}/complete`, data)

// ---------- 阶段6: 增强待办(候选组/认领/转办/委派/会签进度/事件) ----------
// 合并 个人待办 + 候选组(角色)待办 + 已认领, 每条带 candidateGroups/claimed/assignee/multiInstance 等
export const wfTodoEnhanced = () => request.get('/workflow/tasks/todo-enhanced')
export const wfClaimTask = (taskId: string) => request.post(`/workflow/tasks/${taskId}/claim`)
export const wfUnclaimTask = (taskId: string) => request.post(`/workflow/tasks/${taskId}/unclaim`)
export const wfTransferTask = (taskId: string, data: { targetUserId: string; comment?: string }) =>
  request.post(`/workflow/tasks/${taskId}/transfer`, data)
export const wfDelegateTask = (taskId: string, data: { targetUserId: string; comment?: string }) =>
  request.post(`/workflow/tasks/${taskId}/delegate`, data)
// 被委派人办理完成后归还委派人
export const wfResolveTask = (taskId: string, data: { comment?: string }) =>
  request.post(`/workflow/tasks/${taskId}/resolve`, data)
export const wfTaskEvents = (params: { processInstanceId?: string; taskId?: string }) =>
  request.get('/workflow/tasks/events', { params })

// ---------- 阶段6: 定义生命周期 / 按表单发起 / 实例详情(含绑定表单) ----------
export const wfSuspendDefinition = (key: string) =>
  request.post(`/workflow/definitions/${encodeURIComponent(key)}/suspend`)
export const wfActivateDefinition = (key: string) =>
  request.post(`/workflow/definitions/${encodeURIComponent(key)}/activate`)
export const wfDeleteDefinition = (processDefinitionId: string, cascade = false) =>
  request.delete(`/workflow/definitions/${encodeURIComponent(processDefinitionId)}`, { params: { cascade } })
// 按表单数据发起流程(表单数据 ID + 标题), 后端校验表单数据存在并回写 bizKey
export const wfStartByForm = (data: { formDataId: string; title?: string }) =>
  request.post('/workflow/instances/start-by-form', data)
export const wfInstanceDetailWithForm = (id: string) =>
  request.get(`/workflow/instances/${id}/detail-with-form`)

// ---------- 阶段6: 旧 CMPP 工作流迁移归档 ----------
// 旧自研流程定义归档(可选同时部署迁移 BPMN)
export const wfImportLegacyDefs = (data: { deploy: boolean; items: any[] }) =>
  request.post('/workflow/definitions/import-legacy', data)
export const wfImportLegacySchedule = (items: any[]) =>
  request.post('/workflow/legacy/schedule-tasks/import', { items })
export const wfImportLegacySystem = (items: any[]) =>
  request.post('/workflow/legacy/system-tasks/import', { items })
export const wfImportLegacyArchives = (items: any[]) =>
  request.post('/workflow/legacy/archives/import', { items })
export const wfLegacyProcessDefPage = (params: Record<string, unknown>) =>
  request.get('/workflow/legacy/process-defs', { params })
export const wfLegacySchedulePage = (params: Record<string, unknown>) =>
  request.get('/workflow/legacy/schedule-tasks', { params })
export const wfLegacySystemPage = (params: Record<string, unknown>) =>
  request.get('/workflow/legacy/system-tasks', { params })
export const wfLegacyArchivePage = (params: Record<string, unknown>) =>
  request.get('/workflow/legacy/archives', { params })
