import request from '@/utils/request'

// 阶段13a 用户组权限路径规则(保真旧 cmpp_authority: type 授权/排除 + 位掩码 + powerpath 正则)
// 开发者: licx 2026-12 全新重构

export const authorityPage = (params: Record<string, unknown>) =>
  request.get('/system/group-authorities/page', { params })
export const authorityListByGroup = (groupId: number | string) =>
  request.get(`/system/group-authorities/group/${groupId}`)
export const authorityActions = () => request.get('/system/group-authorities/actions')
export const authorityCreate = (data: Record<string, unknown>) =>
  request.post('/system/group-authorities', data)
export const authorityUpdate = (data: Record<string, unknown>) =>
  request.put('/system/group-authorities', data)
export const authorityDelete = (id: number | string) =>
  request.delete(`/system/group-authorities/${id}`)
export const authorityImportLegacy = (data: Record<string, unknown>) =>
  request.post('/system/group-authorities/import', data)
// 复刻旧 SecurityManager 求值(双跑比对)
export const authorityEvaluate = (data: Record<string, unknown>) =>
  request.post('/system/group-authorities/evaluate', data)
