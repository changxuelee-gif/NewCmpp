import request from '@/utils/request'

// 数据订阅(阶段9b-4) —— 对齐旧 cmpp_source / cmpp_source_subscribe
// 数据源 + 订阅(回调/脚本/状态机) + 推送审计 + 数据回放
// 开发者 licx 2026-12

export interface SubSource {
  id?: number | string
  oldId?: number | string
  nodeId?: number | string
  oldNodeId?: number
  name?: string
  formId?: number | string
  oldFormId?: number
  fieldList?: string
  description?: string
  source?: string
  createTime?: string
}

export interface SubSubscription {
  id?: number | string
  oldId?: number | string
  sourceId?: number | string
  oldSourceId?: number
  name?: string
  callBackUrl?: string
  method?: string
  fieldList?: string
  subscribeDate?: string
  lastPushDate?: string
  status?: number
  creator?: string
  scriptContent?: string
  dynIds?: string
  retryCount?: number
  source?: string
  createTime?: string
  // 列表聚合统计(by-source 接口返回)
  totalCount?: number
  successCount?: number
  failCount?: number
  lastPushTime?: string
  lastError?: string
}

export interface SubPushLog {
  id?: number | string
  subscriptionId?: number | string
  sourceId?: number | string
  formId?: number | string
  recordId?: string
  triggerType?: string
  requestUrl?: string
  requestMethod?: string
  requestParams?: string
  responseStatus?: number
  responseBody?: string
  costMs?: number
  status?: string
  errorMessage?: string
  createTime?: string
}

// ---------- 数据源 ----------
export const subSourcePageApi = (params: Record<string, unknown>) =>
  request.get('/sub/sources/page', { params })
export const subSourceStatsApi = () => request.get('/sub/sources/stats')
export const subSourceDetailApi = (id: number | string) => request.get(`/sub/sources/${id}`)
export const subSourceCreateApi = (data: Record<string, unknown>) => request.post('/sub/sources', data)
export const subSourceUpdateApi = (id: number | string, data: Record<string, unknown>) =>
  request.put(`/sub/sources/${id}`, data)
export const subSourceDeleteApi = (id: number | string) => request.delete(`/sub/sources/${id}`)
export const subFormFieldsApi = (formId: number | string) =>
  request.get('/sub/sources/form-fields', { params: { formId } })
export const subSourceImportApi = (data: { sources: unknown[]; subscriptions: unknown[] }) =>
  request.post('/sub/sources/import', data)

// ---------- 订阅 ----------
export const subPageApi = (params: Record<string, unknown>) =>
  request.get('/sub/subscriptions/page', { params })
export const subBySourceApi = (sourceId: number | string) =>
  request.get('/sub/subscriptions/by-source', { params: { sourceId } })
export const subDetailApi = (id: number | string) => request.get(`/sub/subscriptions/${id}`)
export const subCreateApi = (data: Record<string, unknown>) => request.post('/sub/subscriptions', data)
export const subUpdateApi = (id: number | string, data: Record<string, unknown>) =>
  request.put(`/sub/subscriptions/${id}`, data)
export const subDeleteApi = (id: number | string) => request.delete(`/sub/subscriptions/${id}`)
export const subStatusApi = (id: number | string, status: number) =>
  request.put(`/sub/subscriptions/${id}/status`, { status })
export const subTestPushApi = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/sub/subscriptions/${id}/test-push`, data)
export const subReplayApi = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/sub/subscriptions/${id}/replay`, data)
export const subReplayStatusApi = (replayId: string) =>
  request.get('/sub/subscriptions/replay-status', { params: { replayId } })
export const subPushLogPageApi = (params: Record<string, unknown>) =>
  request.get('/sub/subscriptions/push-logs/page', { params })
