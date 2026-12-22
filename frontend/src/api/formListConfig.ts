import request from '@/utils/request'

// 阶段13b XList 列表视图配置(保真旧 cmpp_listConfig / XListAction / ListConfigAction)
// 开发者: licx 2026-12 全新重构

export interface XListColumn {
  title?: string
  field?: string
  tpl?: string
  width?: number
  align?: string
  tipTpl?: string
  isShowTip?: boolean
  isWidthFree?: boolean
  isView?: boolean
}

export interface XListSearchItem {
  field?: string
  title?: string
  op?: string
  ctrl?: string
  width?: number
  dataSourceType?: string
  dataSource?: unknown
  enable?: boolean
}

export interface XListButton {
  id?: string
  text?: string
  iconCls?: string
  order?: number
  js?: string
  script?: string
  afterjs?: string
  isMenuItem?: boolean
}

export interface XListConfig {
  sourceType?: 'default' | 'sql' | 'url'
  txtTitle?: string
  sql?: string
  url?: string
  defaultSort?: { field?: string; order?: string } | null
  neededFields?: string
  pagesize?: number
  autoPagesize?: boolean
  template?: string
  myTemplate?: string
  headInject?: string
  bodyInject?: string
  extOnReadyJs?: string
  aferDataLoadInject?: string
  serverInject?: string
  columns?: XListColumn[]
  search?: XListSearchItem[]
  searchSvr?: XListSearchItem[]
  buttons?: { ext?: XListButton[] }
  enableSearch?: boolean
  enableSearchDb?: boolean
  enableSearchSvr?: boolean
  chkDisplayNumberer?: boolean
  chkDisplayCheckbox?: boolean
  [key: string]: unknown
}

export const xlistPage = (params: Record<string, unknown>) =>
  request.get('/form-list-configs/page', { params })
export const xlistDetail = (id: number | string) =>
  request.get(`/form-list-configs/${id}`)
export const xlistRuntimeConfig = (id: number | string) =>
  request.get(`/form-list-configs/${id}/runtime-config`)
// 免业务权限配置下发(旧 xlist_noauth, 登录即可)
export const xlistPublicRuntimeConfig = (id: number | string) =>
  request.get(`/form-list-configs/public/${id}/runtime-config`)
export const xlistVersions = (id: number | string) =>
  request.get(`/form-list-configs/${id}/versions`)
export const xlistCreate = (data: Record<string, unknown>) =>
  request.post('/form-list-configs', data)
export const xlistUpdate = (data: Record<string, unknown>) =>
  request.put('/form-list-configs', data)
export const xlistDelete = (id: number | string) =>
  request.delete(`/form-list-configs/${id}`)
export const xlistCopy = (id: number | string) =>
  request.post(`/form-list-configs/${id}/copy`)
export const xlistRollback = (id: number | string, versionId: number | string) =>
  request.post(`/form-list-configs/${id}/rollback/${versionId}`)
// 鉴权运行时取数(旧 xlist_auth)
export const xlistData = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/form-list-configs/${id}/data`, data)
// 免业务权限运行时取数(旧 xlist_noauth, 登录即可)
export const xlistPublicData = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/form-list-configs/public/${id}/data`, data)
export const xlistRunScript = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/form-list-configs/${id}/run-script`, data)
