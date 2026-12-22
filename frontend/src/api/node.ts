import request from '@/utils/request'

// 节点(频道)上下文相关接口 —— 阶段9b-6 (licx 2026-12)
// 对齐旧系统 /develop/index.jhtml?nodeId= 与 /runtime/index.jhtml?nodeId= 的当前节点语义。
// 注意: 后端全局 Long->String 序列化(雪花 ID 防 JS 精度丢失), 故 id/currentNodeId 均为 string。

/** 节点简要信息(不含七段环境凭据) */
export interface NodeOption {
  id: string
  nodeCode: string
  oldId?: string
  nodeName: string
  domain?: string
  env?: string
  status?: number
}

/** 当前节点上下文 */
export interface NodeCurrent {
  currentNodeId: string
  defaultNodeId?: string
  nodeSwitchable: boolean
  /** 阶段14g: 是否可切到"全部节点(0)"视角, 仅 admin(后端 GET /current canViewAll) */
  canViewAll?: boolean
  node: NodeOption | null
}

/** 可切换节点下拉(登录即可) */
export const getNodeOptionsApi = () => request.get('/system/node-context/options')

/** 获取当前节点上下文 */
export const getCurrentNodeApi = () => request.get('/system/node-context/current')

/** 切换当前节点(admin 可传 '0'=全部; 入参支持雪花ID或旧编码) */
export const switchNodeApi = (nodeId: string) =>
  request.post('/system/node-context/current', { nodeId })
