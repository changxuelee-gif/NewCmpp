import { defineStore } from 'pinia'
import {
  getNodeOptionsApi,
  getCurrentNodeApi,
  switchNodeApi,
  type NodeOption
} from '@/api/node'

// 节点(频道)上下文 store —— 阶段9b-6 (licx 2026-12); 阶段14g 补 canViewAll 前后端契约
// 设计时(AdminLayout)顶部节点切换器与运行时门户(PortalLayout)共用。
// currentNodeId 统一为新库 sys_node 雪花主键字符串; '0' 表示管理员"全部节点"。
// 全程使用 string: 后端 Long 序列化为字符串, 避免雪花 ID 在 JS Number 中精度丢失。

interface NodeState {
  currentNodeId: string
  options: NodeOption[]
  nodeSwitchable: boolean
  /** 阶段14g: 是否可切到"全部节点(0)"视角, 仅 admin(以后端 GET /current canViewAll 为准) */
  canViewAll: boolean
  loaded: boolean
}

export const useNodeStore = defineStore('node', {
  state: (): NodeState => ({
    currentNodeId: '0',
    options: [],
    nodeSwitchable: false,
    canViewAll: false,
    loaded: false
  }),
  getters: {
    /** 当前选中节点对象('0'=全部时为 null) */
    currentNode: (state): NodeOption | null =>
      state.options.find((n) => n.id === state.currentNodeId) || null,
    /**
     * 切换器下拉选项。
     * 阶段14g: 仅 admin(canViewAll) 置顶"全部节点('0')"; 普通用户即使授权多个节点
     * (nodeSwitchable=true) 也只列其授权节点, 不展示后端必拒的"全部节点"入口。
     */
    switchOptions: (state) => {
      const opts = state.options.map((n) => ({
        value: n.id,
        label: `${n.nodeName}(${n.nodeCode})`
      }))
      if (state.canViewAll) {
        opts.unshift({ value: '0', label: '全部节点(管理员)' })
      }
      return opts
    }
  },
  actions: {
    /** 登录后初始化当前节点与可切换列表(只拉一次) */
    async init() {
      if (this.loaded) return
      try {
        const [curRes, optRes] = await Promise.all([
          getCurrentNodeApi(),
          getNodeOptionsApi()
        ])
        this.currentNodeId = String(curRes.data?.currentNodeId ?? '0')
        this.nodeSwitchable = !!curRes.data?.nodeSwitchable
        this.canViewAll = !!curRes.data?.canViewAll
        this.options = optRes.data || []
        this.loaded = true
        localStorage.setItem('cmpp_current_node', this.currentNodeId)
      } catch {
        // 未登录或会话失效时静默, 由路由守卫/401 拦截器处理
      }
    },
    /** 切换节点并写后端会话; 返回最新上下文 */
    async switchNode(nodeId: string) {
      const res = await switchNodeApi(nodeId)
      this.currentNodeId = String(res.data?.currentNodeId ?? nodeId)
      localStorage.setItem('cmpp_current_node', this.currentNodeId)
      return res.data
    },
    /** 退出登录时重置 */
    reset() {
      this.currentNodeId = '0'
      this.options = []
      this.nodeSwitchable = false
      this.canViewAll = false
      this.loaded = false
      localStorage.removeItem('cmpp_current_node')
    }
  }
})
