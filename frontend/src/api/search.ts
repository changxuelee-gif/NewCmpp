import request from '@/utils/request'

// 阶段 9b-5a 搜索子域(开发者 licx 2026-12)
// 设计时: 搜索索引库台账 CRUD / 重建 / 测试搜索; 运行时: 通用搜索(登录即可, 节点授权后端兜底)

/** 索引库分页 */
export const searchIndexPage = (params: Record<string, unknown>) =>
  request.get('/search/indexes/page', { params })

/** 索引详情 */
export const searchIndexDetail = (id: number | string) =>
  request.get(`/search/indexes/${id}`)

/** 新建索引(后端自动生成 core 名与表单字段 schema) */
export const searchIndexCreate = (data: Record<string, unknown>) =>
  request.post('/search/indexes', data)

/** 更新索引 */
export const searchIndexUpdate = (data: Record<string, unknown>) =>
  request.put('/search/indexes', data)

/** 删除索引(连带文档) */
export const searchIndexRemove = (id: number | string) =>
  request.delete(`/search/indexes/${id}`)

/** 全量重建索引 */
export const searchIndexRebuild = (id: number | string) =>
  request.post(`/search/indexes/${id}/rebuild`)

/** 设计时测试搜索 */
export const searchIndexTest = (id: number | string, data: Record<string, unknown>) =>
  request.post(`/search/indexes/${id}/test`, data)

/** SOLR 引擎状态(阶段10d: 默认关闭/可达性/版本/延迟) */
export const searchSolrStatus = () =>
  request.get('/search/indexes/solr/status')

/** 运行时通用搜索 */
export const searchRuntime = (params: Record<string, unknown>) =>
  request.get('/search/runtime', { params })
