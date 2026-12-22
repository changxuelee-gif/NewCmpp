import request from '@/utils/request'

// 开放接口(阶段9b-3) —— 对齐旧 cmpp_interface(1010 条) + 运行时 + 调用审计
// 管理端 /api/v1/open/interfaces; 运行时 /api/v1/open/runtime/{id} 与旧 URL /runtime/interface_{oldId}.jhtml
// 开发者 licx 2026-12

export interface OpenInterface {
  id?: number | string
  oldId?: number | string
  nodeId?: number | string
  oldNodeId?: number
  name?: string
  creator?: string
  paramsJson?: string
  description?: string
  reqLogin?: number
  status?: number
  signRequired?: number // 阶段14a: 1=强制 HMAC 签名(商用增强, 旧系统无)
  adapterId?: number | string // 阶段14a: 绑定字段适配器
  scriptContent?: string
  templateContent?: string
  source?: string
  callCount?: number
  createTime?: string
}

export interface OpenApiCallLog {
  id?: number | string
  interfaceId?: number | string
  oldInterfaceId?: number | string
  nodeId?: number | string
  callerIp?: string
  userAgent?: string
  requestMethod?: string
  requestUri?: string
  requestParams?: string
  responseStatus?: number
  costMs?: number
  status?: string
  errorMessage?: string
  callerUserId?: number | string
  callerName?: string
  createTime?: string
}

// ---------- 管理端 ----------
export const openInterfacePageApi = (params: Record<string, unknown>) =>
  request.get('/open/interfaces/page', { params })
export const openInterfaceStatsApi = () => request.get('/open/interfaces/stats')
export const openInterfaceDetailApi = (id: number | string) => request.get(`/open/interfaces/${id}`)
export const openInterfaceCreateApi = (data: Record<string, unknown>) => request.post('/open/interfaces', data)
export const openInterfaceUpdateApi = (id: number | string, data: Record<string, unknown>) =>
  request.put(`/open/interfaces/${id}`, data)
export const openInterfaceDeleteApi = (id: number | string) => request.delete(`/open/interfaces/${id}`)
export const openScriptSaveApi = (id: number | string, content: string) =>
  request.put(`/open/interfaces/${id}/script`, { content })
export const openTemplateSaveApi = (id: number | string, content: string) =>
  request.put(`/open/interfaces/${id}/template`, { content })
export const openInterfaceImportApi = (data: { interfaces: OpenInterface[] }) =>
  request.post('/open/interfaces/import', data)
export const openCallLogPageApi = (params: Record<string, unknown>) =>
  request.get('/open/interfaces/call-logs/page', { params })

// ---------- 运行时 URL(供前端复制/打开) ----------
export const openRuntimeUrl = (id: number | string) => `/api/v1/open/runtime/${id}`
export const openLegacyRuntimeUrl = (oldId: number | string) => `/runtime/interface_${oldId}.jhtml`

// ===== 阶段14a 应用凭证(签名鉴权 · 商用增强, 旧系统无) =====
export interface OpenAppCredential {
  id?: number | string
  nodeId?: number | string
  appKey?: string
  appSecretCipher?: string
  appSecret?: string // 仅创建/重置时一次性返回
  appName?: string
  status?: number
  expireTime?: string
  allowedInterfaceIds?: string
  remark?: string
  createTime?: string
}

export const appCredentialPageApi = (params: Record<string, unknown>) =>
  request.get('/open/app-credentials/page', { params })
export const appCredentialDetailApi = (id: number | string) => request.get(`/open/app-credentials/${id}`)
export const appCredentialCreateApi = (data: Record<string, unknown>) => request.post('/open/app-credentials', data)
export const appCredentialUpdateApi = (id: number | string, data: Record<string, unknown>) =>
  request.put(`/open/app-credentials/${id}`, data)
export const appCredentialDeleteApi = (id: number | string) => request.delete(`/open/app-credentials/${id}`)
export const appCredentialResetSecretApi = (id: number | string) =>
  request.post(`/open/app-credentials/${id}/reset-secret`)
export const appCredentialStatusApi = (id: number | string, status: number) =>
  request.put(`/open/app-credentials/${id}/status`, null, { params: { status } })

// ===== 阶段14a 字段适配器(保真旧 XAdapter/AdapterService) =====
export interface OpenFieldAdapter {
  id?: number | string
  nodeId?: number | string
  adapterCode?: string
  adapterName?: string
  adapterType?: string
  sysFormId?: number | string
  localFormId?: number | string
  listId?: number | string
  fieldMap?: string
  inScriptKey?: string
  status?: number
  remark?: string
  createTime?: string
}

export const fieldAdapterPageApi = (params: Record<string, unknown>) =>
  request.get('/open/field-adapters/page', { params })
export const fieldAdapterDetailApi = (id: number | string) => request.get(`/open/field-adapters/${id}`)
export const fieldAdapterCreateApi = (data: Record<string, unknown>) => request.post('/open/field-adapters', data)
export const fieldAdapterUpdateApi = (id: number | string, data: Record<string, unknown>) =>
  request.put(`/open/field-adapters/${id}`, data)
export const fieldAdapterDeleteApi = (id: number | string) => request.delete(`/open/field-adapters/${id}`)
export const fieldAdapterTransformApi = (data: Record<string, unknown>) =>
  request.post('/open/field-adapters/transform', data)
export const fieldAdapterInvokeApi = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/open/field-adapters/${id}/invoke`, data)
