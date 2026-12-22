import request from '@/utils/request'

// 业务域: 表单/内容/资源/模板/监控 (licx 2026-12)

// ---------- 表单引擎 ----------
export const formPage = (params: Record<string, unknown>) => request.get('/forms/page', { params })
export const formGet = (id: number | string) => request.get(`/forms/${id}`)
export const formCreate = (data: Record<string, unknown>) => request.post('/forms', data)
export const formUpdate = (data: Record<string, unknown>) => request.put('/forms', data)
export const formDelete = (id: number | string) => request.delete(`/forms/${id}`)
export const formPublish = (id: number | string) => request.put(`/forms/${id}/publish`)
export const formDataPage = (formId: number | string, params: Record<string, unknown>) =>
  request.get(`/forms/${formId}/data/page`, { params })
export const formDataSave = (data: Record<string, unknown>) => request.post('/forms/data', data)
export const formDataDelete = (id: number | string) => request.delete(`/forms/data/${id}`)
// 阶段2: 按 Schema 校验提交 / 数据详情
export const formSubmitData = (data: Record<string, unknown>) => request.post('/forms/data/submit', data)
export const formDataDetail = (id: number | string) => request.get(`/forms/data/${id}`)
// 阶段5: 旧 CMPP 配置导入 / 通用定义导入 / CSV 导出 / frm_* 批量迁移 / 批次回滚 (licx 2026-12)
export const formImportLegacy = (forms: Record<string, unknown>[]) =>
  request.post('/forms/import/legacy', { forms })
export const formImport = (forms: Record<string, unknown>[]) =>
  request.post('/forms/import', { forms })
// CSV 为文件流, responseType=blob; 响应拦截器对 blob 直接返回完整 response
export const formDataExportCsv = (formId: number | string, params: Record<string, unknown>) =>
  request.get(`/forms/${formId}/data/export`, { params, responseType: 'blob' })
export const formDataImportBatch = (formId: number | string, batchId: string, rows: Record<string, unknown>[]) =>
  request.post(`/forms/${formId}/data/import-batch`, { batchId, rows })
export const formDataRollbackBatch = (batchId: string) =>
  request.delete(`/forms/data/batch/${batchId}`)

// ---------- 内容管理 ----------
export const contentPage = (params: Record<string, unknown>) => request.get('/contents/page', { params })
export const contentCreate = (data: Record<string, unknown>) => request.post('/contents', data)
export const contentUpdate = (data: Record<string, unknown>) => request.put('/contents', data)
export const contentDelete = (id: number | string) => request.delete(`/contents/${id}`)
export const contentPublish = (id: number | string) => request.put(`/contents/${id}/publish`)
export const contentOffline = (id: number | string) => request.put(`/contents/${id}/offline`)

// ---------- 资源库 ----------
export const resourcePage = (params: Record<string, unknown>) => request.get('/resources/page', { params })
export const resourceUpload = (formData: FormData) =>
  request.post('/resources/upload', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
export const resourceDelete = (id: number | string) => request.delete(`/resources/${id}`)

// ---------- 发布模板 ----------
export const templatePage = (params: Record<string, unknown>) => request.get('/templates/page', { params })
export const templateCreate = (data: Record<string, unknown>) => request.post('/templates', data)
export const templateUpdate = (data: Record<string, unknown>) => request.put('/templates', data)
export const templateDelete = (id: number | string) => request.delete(`/templates/${id}`)

// ---------- 监控 ----------
export const monitorHealth = () => request.get('/monitor/health')
