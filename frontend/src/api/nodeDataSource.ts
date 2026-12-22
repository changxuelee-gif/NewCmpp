import request from '@/utils/request'

// 阶段 10c 节点动态数据源连接池 API(默认关闭/不替换中心库, 开发者 licx 2026-12)
// 设计时管理端走 system:node:list/edit; 节点授权由后端 DataScopeHelper 兜底。

/** 节点数据源配置(开关/白名单/池参数) */
export const nodeDsConfig = () => request.get('/node-datasource/config')

/** 更新当前实例内存配置(重启回 application.yml/环境变量默认) */
export const nodeDsUpdateConfig = (data: {
  enabled?: boolean
  routingEnabled?: boolean
  allowedNodeIds?: string[]
}) => request.put('/node-datasource/config', data)

/** 节点 master/slave 池状态与指标 */
export const nodeDsStatus = (nodeId: number | string) =>
  request.get(`/node-datasource/nodes/${nodeId}/status`)

/** 预热/重建节点段连接池 segment=master/slave */
export const nodeDsInit = (nodeId: number | string, segment: string) =>
  request.post(`/node-datasource/nodes/${nodeId}/pools/${segment}/init`)

/** 关闭节点段连接池 */
export const nodeDsClose = (nodeId: number | string, segment: string) =>
  request.post(`/node-datasource/nodes/${nodeId}/pools/${segment}/close`)

/** 刷新节点全部连接池 */
export const nodeDsRefresh = (nodeId: number | string) =>
  request.post(`/node-datasource/nodes/${nodeId}/pools/refresh`)

/** 池化连接测试(SELECT 1) */
export const nodeDsTest = (nodeId: number | string, segment: string) =>
  request.post(`/node-datasource/nodes/${nodeId}/pools/${segment}/test`)

/** 节点段连接池指标 */
export const nodeDsMetrics = (nodeId: number | string, segment: string) =>
  request.get(`/node-datasource/nodes/${nodeId}/pools/${segment}/metrics`)
