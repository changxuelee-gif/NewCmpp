import request from '@/utils/request'

// 阶段7 脚本引擎(沙箱/插件/调试/版本) 开发者: licx 2026-12

// ---------- 脚本定义 ----------
export const scriptDefPage = (params: Record<string, unknown>) =>
  request.get('/script/def/page', { params })
export const scriptDefDetail = (id: string | number) =>
  request.get(`/script/def/${id}`)
export const scriptDefSave = (data: Record<string, unknown>) =>
  request.post('/script/def/save', data)
export const scriptDefRemove = (id: string | number) =>
  request.delete(`/script/def/${id}`)
export const scriptDefVersions = (id: string | number) =>
  request.get(`/script/def/${id}/versions`)
export const scriptDefRollback = (id: string | number, versionNo: number, changeNote?: string) =>
  request.post(`/script/def/${id}/rollback`, null, { params: { versionNo, changeNote } })
export const scriptDefStatus = (id: string | number, status: number) =>
  request.put(`/script/def/${id}/status`, null, { params: { status } })
export const scriptDefImportLegacy = (items: unknown[]) =>
  request.post('/script/def/import-legacy', { items })

// ---------- 调试/运行 ----------
export const scriptExecDebug = (data: Record<string, unknown>) =>
  request.post('/script/exec/debug', data)
export const scriptExecLogs = (params: Record<string, unknown>) =>
  request.get('/script/exec/logs/page', { params })

// ---------- 插件中心 ----------
export const scriptPluginBuiltin = () => request.get('/script/plugin/builtin')
export const scriptPluginLegacyPage = (params: Record<string, unknown>) =>
  request.get('/script/plugin/legacy/page', { params })
export const scriptPluginLegacyImport = (items: unknown[]) =>
  request.post('/script/plugin/legacy/import', { items })
