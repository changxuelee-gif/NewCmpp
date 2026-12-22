import request from '@/utils/request'

// 阶段14b 旧 DataProvider 通用数据查询兼容 + Proxy 服务端代理安全重建
// 开发者 licx 2026-12
// 旧入口: /runtime/dataProvider.jhtml、/runtime/dataProvider!getDataById.jhtml
//         /runtime/proxy.jhtml、/runtime/proxy!sendGet.jhtml、/runtime/proxy!sendPost.jhtml、/runtime/proxy!image.jhtml

export interface DataProviderQuery {
  nodeId?: string | number
  formId?: string | number
  listId?: string | number
  dataId?: string | number
  from?: string
  fields?: string
  where?: string
  q?: string
  sorts?: string
  start?: number
  limit?: number
  callback?: string
  ext?: string
}

export interface ProxyConfig {
  id?: number | string
  nodeId?: number | string
  configName?: string
  enabled?: number
  allowedHosts?: string
  allowedMethods?: string
  connectTimeoutMs?: number
  readTimeoutMs?: number
  maxBytes?: number
  followRedirects?: number
  allowPrivateNetwork?: number
  allowAnonymous?: number
  remark?: string
  createTime?: string
}

export interface ProxyResult {
  statusCode?: number
  contentType?: string
  bytes?: number
  costMs?: number
  finalUrl?: string
  result?: string
  blockedReason?: string
  truncated?: boolean
  bodyPreview?: string
}

// ===== DataProvider =====
export const dataProviderQueryApi = (data: DataProviderQuery) =>
  request.post('/runtime/data-provider/query', data)

export const dataProviderGetByIdApi = (params: DataProviderQuery) =>
  request.get('/runtime/data-provider/get-by-id', { params })

// ===== Proxy 配置管理 =====
export const proxyConfigPageApi = (params: any) =>
  request.get('/open/proxy-config/page', { params })

export const proxyConfigDetailApi = (id: number | string) =>
  request.get(`/open/proxy-config/${id}`)

export const proxyConfigCreateApi = (data: ProxyConfig) =>
  request.post('/open/proxy-config', data)

export const proxyConfigUpdateApi = (id: number | string, data: ProxyConfig) =>
  request.put(`/open/proxy-config/${id}`, data)

export const proxyConfigDeleteApi = (id: number | string) =>
  request.delete(`/open/proxy-config/${id}`)

export const proxyConfigTestApi = (id: number | string, data: { url: string; method?: string }) =>
  request.post(`/open/proxy-config/${id}/test`, data)

export const proxyCallLogsApi = (params: any) =>
  request.get('/open/proxy-config/call-logs/page', { params })

// ===== Proxy 执行(新 REST, 登录) =====
export const proxyExecuteApi = (data: {
  nodeId?: number | string
  url: string
  method?: string
  params?: Record<string, string>
  paramsJson?: string
}) => request.post('/runtime/proxy/execute', data)
