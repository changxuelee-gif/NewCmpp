import request from '@/utils/request'

// 平台支撑 - 站内消息/公告 (licx 2026-12 阶段9b-1)
// 对应旧 cmpp_message; 后端 /api/v1/messages
export const messagePage = (params: Record<string, unknown>) => request.get('/messages/page', { params })
export const messageDetail = (id: number | string) => request.get(`/messages/${id}`)
export const messageCreate = (data: Record<string, unknown>) => request.post('/messages', data)
export const messageUpdate = (data: Record<string, unknown>) => request.put('/messages', data)
export const messageDelete = (id: number | string) => request.delete(`/messages/${id}`)
export const messageActive = (params: Record<string, unknown>) => request.get('/messages/active', { params })
export const messageImport = (items: Record<string, unknown>[]) => request.post('/messages/import', { items })
