import request from '@/utils/request'

// 阶段8 动态发布(模板/页面/运行监控) 开发者: licx 2026-12
// 说明: request 拦截器返回统一 Result, 页面侧取 res.data。

// ---------- 发布模板 ----------
export const tplPage = (params: Record<string, unknown>) =>
  request.get('/templates/page', { params })
export const tplDetail = (id: string | number) =>
  request.get(`/templates/${id}`)
export const tplCreate = (data: Record<string, unknown>) =>
  request.post('/templates', data)
export const tplUpdate = (data: Record<string, unknown>) =>
  request.put('/templates', data)
export const tplRemove = (id: string | number) =>
  request.delete(`/templates/${id}`)
export const tplVersions = (id: string | number) =>
  request.get(`/templates/${id}/versions`)
export const tplRollback = (id: string | number, versionNo: number, changeNote?: string) =>
  request.post(`/templates/${id}/rollback`, null, { params: { versionNo, changeNote } })
export const tplPreview = (content: string, data: Record<string, unknown>) =>
  request.post('/templates/preview', { content, data })

// ---------- 页面定义 ----------
export const pagePage = (params: Record<string, unknown>) =>
  request.get('/publish/pages/page', { params })
export const pageDetail = (id: string | number) =>
  request.get(`/publish/pages/${id}`)
export const pageCreate = (data: Record<string, unknown>) =>
  request.post('/publish/pages', data)
export const pageUpdate = (data: Record<string, unknown>) =>
  request.put('/publish/pages', data)
export const pageRemove = (id: string | number) =>
  request.delete(`/publish/pages/${id}`)
export const pagePublish = (id: string | number) =>
  request.post(`/publish/pages/${id}/publish`)
export const pageOffline = (id: string | number) =>
  request.post(`/publish/pages/${id}/offline`)
export const pageEvict = (id: string | number) =>
  request.post(`/publish/pages/${id}/evict`)
export const pageEvictAll = () =>
  request.post('/publish/pages/evict-all')
export const pageCache = () =>
  request.get('/publish/pages/cache')
export const pageImportLegacy = (items: unknown[]) =>
  request.post('/publish/pages/import-legacy', { items })

// ---------- 运行监控 ----------
export const monitorCache = () =>
  request.get('/publish/monitor/cache')
export const monitorEvictAll = () =>
  request.post('/publish/monitor/cache/evict')
export const monitorAccessLog = (params: Record<string, unknown>) =>
  request.get('/publish/monitor/access-log/page', { params })
export const monitorStats = () =>
  request.get('/publish/monitor/access-stats')
