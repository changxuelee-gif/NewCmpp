import request from '@/utils/request'

// 阶段 10a 节点物理环境运行时 API(对齐旧 NodeEnv/EnvPlugin, 开发者 licx 2026-12)
// 设计时管理端走 system:node:list/edit; 运行时 /runtime 登录即可, 节点授权后端兜底。

/** 节点七段环境快照 */
export const nodeEnvSnapshot = (nodeId: number | string) =>
  request.get(`/node-env/nodes/${nodeId}/snapshot`)

/** 节点环境变量列表 */
export const nodeEnvList = (nodeId: number | string) =>
  request.get(`/node-env/nodes/${nodeId}/env`)

/** 批量保存环境变量(热更新) */
export const nodeEnvSave = (nodeId: number | string, env: Record<string, unknown>[]) =>
  request.put(`/node-env/nodes/${nodeId}/env`, { env })

/** 新增/更新单个环境变量 */
export const nodeEnvSetItem = (nodeId: number | string, data: { key: string; value: string; desc?: string }) =>
  request.post(`/node-env/nodes/${nodeId}/env/item`, data)

/** 删除指定环境变量 */
export const nodeEnvDeleteItem = (nodeId: number | string, key: string) =>
  request.delete(`/node-env/nodes/${nodeId}/env/item`, { params: { key } })

/** 刷新全部节点环境缓存 */
export const nodeEnvRefresh = (nodeId: number | string) =>
  request.post(`/node-env/nodes/${nodeId}/refresh`)

/** 物理连接测试 segment: master/slave/publicSearch/privateSearch/nosql/remote */
export const nodeEnvTest = (nodeId: number | string, segment: string) =>
  request.post(`/node-env/nodes/${nodeId}/test-connection`, null, { params: { segment } })

/** 运行时按节点+key 取环境变量(登录即可) */
export const nodeEnvRuntime = (params: { nodeId: number | string; key: string }) =>
  request.get('/node-env/runtime', { params })
