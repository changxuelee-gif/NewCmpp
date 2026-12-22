import request from '@/utils/request'

// 资源库(阶段9b-2) —— 对齐旧 cmpp_resource_file / cmpp_resource_folder
// 后端 /api/v1/resources; 开发者 licx 2026-12

export interface ResourceFile {
  id?: number | string
  oldId?: number | string
  nodeId?: number | string
  folderId?: number | string
  fileName?: string
  originalName?: string
  fileUrl?: string
  fileSize?: number
  contentType?: string
  storageType?: string
  md5?: string
  fileDesc?: string
  fileType?: string
  distributionAddress?: string
  author?: string
  oldParentId?: number
  lastModify?: string
  legacyEnabled?: number
  createTime?: string
}

export interface ResourceFolder {
  id?: number | string
  oldId?: number | string
  nodeId?: number | string
  oldNodeId?: number | string
  folderName?: string
  folderPath?: string
  parentId?: number | string
  oldParentId?: number
  distributionEnabled?: boolean
  distributionPath?: string
  author?: string
  children?: ResourceFolder[]
}

// ---------- 文件 ----------
export const resourcePageApi = (params: Record<string, unknown>) =>
  request.get('/resources/page', { params })
export const resourceStatsApi = () => request.get('/resources/stats')
export const resourceUploadApi = (formData: FormData) =>
  request.post('/resources/upload', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
export const resourceDetailApi = (id: number | string) => request.get(`/resources/${id}`)
export const resourceUpdateApi = (data: Record<string, unknown>) =>
  request.put(`/resources/${data.id}`, data)
export const resourceDeleteApi = (id: number | string) => request.delete(`/resources/${id}`)
export const resourceContentApi = (id: number | string) => request.get(`/resources/${id}/content`)
export const resourceSaveContentApi = (id: number | string, content: string) =>
  request.put(`/resources/${id}/content`, { content })
export const resourceImportApi = (data: { folders: ResourceFolder[]; files: ResourceFile[] }) =>
  request.post('/resources/import', data)

// ---------- 文件夹 ----------
export const folderListApi = (nodeId?: number | string) =>
  request.get('/resources/folder/list', { params: { nodeId } })
export const folderCreateApi = (data: Record<string, unknown>) => request.post('/resources/folder', data)
export const folderUpdateApi = (id: number | string, data: Record<string, unknown>) =>
  request.put(`/resources/folder/${id}`, data)
export const folderDeleteApi = (id: number | string) => request.delete(`/resources/folder/${id}`)
