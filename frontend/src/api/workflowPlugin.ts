import request from '@/utils/request'

// 工作流插件运行状态 (阶段14d, 对齐旧 PluginStatusMapper/queryPluginStatus) 开发者: licx 2026-12

// 插件状态分页(管理视图)
export const wfPluginStatusPage = (params: Record<string, unknown>) =>
  request.get('/workflow/plugin-status/page', { params })

// 按流程实例查插件状态(保真旧 getPluginStatus)
export const wfPluginStatusByInstance = (instanceId: string) =>
  request.get(`/workflow/plugin-status/instance/${encodeURIComponent(instanceId)}`)

// 按 节点+表单+业务键(articleId) 反查(旧 queryPluginStatus 形态)
export const wfPluginStatusResolve = (params: { nodeId?: string | number; formId?: string | number; articleId?: string }) =>
  request.get('/workflow/plugin-status/resolve', { params })

// 手动试跑脚本条件(不依赖流程实例)
export const wfPluginStatusTestRun = (data: { scriptCode: string; mode: 'CONDITION' | 'SWITCH'; params?: Record<string, unknown> }) =>
  request.post('/workflow/plugin-status/test-run', data)
