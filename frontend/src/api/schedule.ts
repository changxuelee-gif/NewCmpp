import request from '@/utils/request'

// 阶段9a 平台支撑: 定时任务调度中心 + 监控指标时序  开发者: licx 2026-12
// 说明: request 拦截器返回统一 Result, 页面侧取 res.data; baseURL 已含 /api/v1。

// ---------- 定时任务 ----------
export const taskPage = (params: Record<string, unknown>) =>
  request.get('/schedule/tasks/page', { params })
export const taskStats = () =>
  request.get('/schedule/tasks/stats')
export const taskDetail = (id: string | number) =>
  request.get(`/schedule/tasks/${id}`)
export const taskCreate = (data: Record<string, unknown>) =>
  request.post('/schedule/tasks', data)
export const taskUpdate = (data: Record<string, unknown>) =>
  request.put('/schedule/tasks', data)
export const taskRemove = (id: string | number) =>
  request.delete(`/schedule/tasks/${id}`)
export const taskEnable = (id: string | number) =>
  request.post(`/schedule/tasks/${id}/enable`)
export const taskDisable = (id: string | number) =>
  request.post(`/schedule/tasks/${id}/disable`)
export const taskRun = (id: string | number) =>
  request.post(`/schedule/tasks/${id}/run`)
export const taskLogs = (id: string | number, params: Record<string, unknown>) =>
  request.get(`/schedule/tasks/${id}/logs`, { params })
export const taskAllLogs = (params: Record<string, unknown>) =>
  request.get('/schedule/tasks/logs/page', { params })
export const taskImportLegacy = () =>
  request.post('/schedule/tasks/import-legacy')

// ---------- 监控指标 ----------
export const metricPage = (params: Record<string, unknown>) =>
  request.get('/schedule/metrics/page', { params })
export const metricNames = () =>
  request.get('/schedule/metrics/names')
export const metricTrend = (params: Record<string, unknown>) =>
  request.get('/schedule/metrics/trend', { params })
export const metricImport = (items: unknown[]) =>
  request.post('/schedule/metrics/import', { items })
