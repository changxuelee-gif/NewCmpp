import request from '@/utils/request'

// 系统管理: 用户/角色/菜单/节点/操作日志/登录日志/在线用户 (licx 2026-12 阶段4)

// ---------- 用户 ----------
export const userPage = (params: Record<string, unknown>) => request.get('/system/users/page', { params })
export const userCreate = (data: Record<string, unknown>) => request.post('/system/users', data)
export const userUpdate = (data: Record<string, unknown>) => request.put('/system/users', data)
export const userDelete = (id: number | string) => request.delete(`/system/users/${id}`)
export const userResetPassword = (id: number | string, password: string) =>
  request.put(`/system/users/${id}/reset-password`, null, { params: { password } })
export const userRoleIds = (id: number | string) => request.get(`/system/users/${id}/role-ids`)
export const userAssignRoles = (id: number | string, roleIds: (number | string)[]) =>
  request.put(`/system/users/${id}/roles`, { roleIds })
// 阶段9b-6b-2c: 旧 cmpp_user 幂等导入(旧16位MD5哈希原样保留, 首次登录成功升级BCrypt)
export const userImportLegacy = (users: Record<string, unknown>[]) =>
  request.post('/system/users/import-legacy', { users })

// ---------- 角色 ----------
export const rolePage = (params: Record<string, unknown>) => request.get('/system/roles/page', { params })
export const roleList = () => request.get('/system/roles/list')
export const roleCreate = (data: Record<string, unknown>) => request.post('/system/roles', data)
export const roleUpdate = (data: Record<string, unknown>) => request.put('/system/roles', data)
export const roleDelete = (id: number | string) => request.delete(`/system/roles/${id}`)
export const roleMenuIds = (id: number | string) => request.get(`/system/roles/${id}/menu-ids`)
export const roleAssignMenus = (id: number | string, menuIds: (number | string)[]) =>
  request.put(`/system/roles/${id}/menus`, { menuIds })

// ---------- 菜单 ----------
export const menuList = () => request.get('/system/menus/list')
export const menuCreate = (data: Record<string, unknown>) => request.post('/system/menus', data)
export const menuUpdate = (data: Record<string, unknown>) => request.put('/system/menus', data)
export const menuDelete = (id: number | string) => request.delete(`/system/menus/${id}`)

// ---------- 频道节点 ----------
export const nodePage = (params: Record<string, unknown>) => request.get('/system/nodes/page', { params })
export const nodeList = () => request.get('/system/nodes/list')
// 阶段16: 节点详情(含七段环境 JSON 与 developWelcomeUrl), 根页卡片「修改/查看/设计时配置」回显用
export const nodeDetail = (id: number | string) => request.get(`/system/nodes/${id}`)
export const nodeCreate = (data: Record<string, unknown>) => request.post('/system/nodes', data)
export const nodeUpdate = (data: Record<string, unknown>) => request.put('/system/nodes', data)
export const nodeDelete = (id: number | string) => request.delete(`/system/nodes/${id}`)
// 阶段9b-1: 旧 cmpp_node 幂等导入(迁移脚本调用, 前端一般不直接触发)
export const nodeImport = (items: Record<string, unknown>[]) => request.post('/system/nodes/import', { items })

// ---------- 操作日志 ----------
export const operLogPage = (params: Record<string, unknown>) => request.get('/system/oper-logs/page', { params })
export const operLogDelete = (ids: string) => request.delete(`/system/oper-logs/${ids}`)

// ---------- 登录日志 ----------
export const loginLogPage = (params: Record<string, unknown>) => request.get('/system/login-logs/page', { params })
export const loginLogDelete = (ids: string) => request.delete(`/system/login-logs/${ids}`)

// ---------- 在线用户 ----------
export const onlineList = () => request.get('/system/online/list')
export const onlineKickout = (tokenValue: string) => request.delete(`/system/online/${tokenValue}`)
