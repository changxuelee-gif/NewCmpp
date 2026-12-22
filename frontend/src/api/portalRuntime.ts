import request from '@/utils/request'

// 运行时业务门户 API —— 阶段9b-6b-2b (licx 2026-12)
// 对齐旧系统 runtime 命名空间: 业务操作人员登录即可访问, 不挂设计时功能权限;
// 节点访问授权由后端 DataScopeHelper 兜底(越权 nodeId 返回 10003), 行级 data_scope 灰度。
// 待办审批复用 /workflow/tasks/* (后端本就登录即可), 见 api/workflow.ts。

/** 运行时-可填报表单分页 */
export const rtFormsPage = (params: Record<string, unknown>) =>
  request.get('/portal/runtime/forms', { params })

/** 运行时-表单定义详情(填报渲染) */
export const rtFormGet = (id: number | string) =>
  request.get(`/portal/runtime/forms/${id}`)

/** 运行时-提交表单数据 */
export const rtFormSubmit = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/portal/runtime/forms/${id}/submit`, data)

/** 运行时-当前节点有效消息/公告 */
export const rtMessages = (params: Record<string, unknown>) =>
  request.get('/portal/runtime/messages', { params })

/** 运行时-节点内容分页 */
export const rtContentsPage = (params: Record<string, unknown>) =>
  request.get('/portal/runtime/contents', { params })

/** 运行时-内容关键字搜索(标题/摘要/正文) */
export const rtSearch = (params: Record<string, unknown>) =>
  request.get('/portal/runtime/search', { params })

// ---------- 运行时资源中心(阶段18a, 对齐老 runtime/resource + ResourceMgrAction) ----------
// 登录即可, 后端按 nodeId 节点授权兜底; 复用设计时资源存储, 不挂 resource:* 功能权限。
export interface RtResourceFile {
  id?: number | string
  nodeId?: number | string
  folderId?: number | string
  originalName?: string
  fileUrl?: string
  fileSize?: number
  contentType?: string
  fileType?: string
  fileDesc?: string
  author?: string
  createTime?: string
  lastModify?: string
}
export interface RtResourceFolder {
  id?: number | string
  nodeId?: number | string
  folderName?: string
  parentId?: number | string
  children?: RtResourceFolder[]
}

/** 运行时-资源文件分页 */
export const rtResourcePage = (params: Record<string, unknown>) =>
  request.get('/portal/resources/page', { params })
/** 运行时-文件夹平铺列表 */
export const rtFolderList = (nodeId?: number | string) =>
  request.get('/portal/resources/folder/list', { params: { nodeId } })
/** 运行时-上传资源 */
export const rtResourceUpload = (formData: FormData) =>
  request.post('/portal/resources/upload', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
/** 运行时-新建文件夹 */
export const rtFolderCreate = (data: Record<string, unknown>) =>
  request.post('/portal/resources/folder', data)
/** 运行时-重命名文件夹 */
export const rtFolderRename = (id: number | string, folderName: string) =>
  request.put(`/portal/resources/folder/${id}`, { folderName })
/** 运行时-删除文件夹(递归) */
export const rtFolderDelete = (id: number | string) =>
  request.delete(`/portal/resources/folder/${id}`)
/** 运行时-删除资源文件 */
export const rtResourceDelete = (id: number | string) =>
  request.delete(`/portal/resources/${id}`)
/** 运行时-读取文本内容 */
export const rtResourceContent = (id: number | string) =>
  request.get(`/portal/resources/${id}/content`)
/** 运行时-保存文本内容 */
export const rtResourceSaveContent = (id: number | string, content: string) =>
  request.put(`/portal/resources/${id}/content`, { content })

// ---------- 运行时脚本执行日志(阶段18b, 对齐老 runtime/script/searchlog.ftl) ----------
export interface RtScriptExecLog {
  id?: number | string
  scriptId?: number | string
  scriptCode?: string
  nodeId?: number | string
  versionNo?: number
  triggerType?: string
  operatorId?: number | string
  operatorName?: string
  paramsJson?: string
  resultText?: string
  stdoutText?: string
  status?: string
  errorMessage?: string
  costMs?: number
  createTime?: string
}

/** 运行时-脚本执行日志分页(节点授权; 时间/关键词/状态筛选) */
export const rtScriptLogPage = (params: Record<string, unknown>) =>
  request.get('/portal/runtime/script-logs/page', { params })
/** 运行时-脚本执行日志详情 */
export const rtScriptLogDetail = (id: number | string) =>
  request.get(`/portal/runtime/script-logs/${id}`)
