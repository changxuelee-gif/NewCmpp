import request from '@/utils/request'

// 阶段9b-6b 用户组(对齐旧 cmpp_group/cmpp_user_group) + 用户节点授权
// 开发者: licx 2026-12 全新重构

// ---------- 用户组 ----------
export const groupPage = (params: Record<string, unknown>) =>
  request.get('/system/user-groups/page', { params })
export const groupList = () => request.get('/system/user-groups/list')
export const groupCreate = (data: Record<string, unknown>) => request.post('/system/user-groups', data)
export const groupUpdate = (data: Record<string, unknown>) => request.put('/system/user-groups', data)
export const groupDelete = (id: number | string) => request.delete(`/system/user-groups/${id}`)
export const groupMemberIds = (id: number | string) => request.get(`/system/user-groups/${id}/members`)
export const groupAssignMembers = (id: number | string, userIds: (number | string)[]) =>
  request.put(`/system/user-groups/${id}/members`, { userIds })
// 旧 cmpp_group/cmpp_user_group 幂等导入(迁移脚本/运维手动触发)
export const groupImportLegacy = (data: Record<string, unknown>) =>
  request.post('/system/user-groups/import', data)

// ---------- 用户-节点授权 ----------
export const userNodeList = (userId: number | string) =>
  request.get(`/system/user-nodes/user/${userId}`)
export const userNodeAssign = (userId: number | string, nodeIds: (number | string)[]) =>
  request.put(`/system/user-nodes/user/${userId}`, { nodeIds })
// 当前登录用户可访问节点(登录即可)
export const myNodes = () => request.get('/system/user-nodes/my-nodes')
