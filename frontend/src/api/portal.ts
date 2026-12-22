import request from '@/utils/request'

// 节点运行时门户配置接口 —— 阶段9b-6 (licx 2026-12)
// 对齐旧系统: 每个节点独立的运行时菜单(cmpp_script ScriptType.sysMenu, bizId=nodeId)
// 与运行时配置(runtimeConfig: welcomeUrl/headInject/bodyInject/changelogInject)。
// 设计时(develop)保存, 运行时(runtime)按当前节点读取渲染。
//
// 阶段15(2026-12-21): 菜单模型对齐老系统 runtime/index.ftl 的 readSysMenu JSON 结构
//   { topBar: { children: [ {text,url,blank,tooltip} ] },
//     accordion: [ { title, tooltip, children: [ {text,url,blank,tooltip,children?} ], dataUrl?, asyn? } ] }
// 同时兼容阶段9b-6 旧版扁平数组 [ {key,title,icon,path} ]。

/** 运行时菜单项(兼容旧 sysMenu 字段 text/url 与新字段 title/path) */
export interface PortalMenu {
  /** 菜单唯一标识(旧扁平模型); 老结构可缺省, 前端按 path/url 生成 */
  key?: string
  /** 菜单显示名(新字段) */
  title?: string
  /** 菜单显示名(旧 sysMenu 字段, 与 title 二选一) */
  text?: string
  /** Element Plus 图标组件名(全局注册), 如 HomeFilled */
  icon?: string
  /** 跳转路径(新字段): /runtime/* 门户内页; http(s) 外链; 其余为设计时模块路由 */
  path?: string
  /** 跳转地址(旧 sysMenu 字段, 与 path 二选一) */
  url?: string
  /** 是否新窗口打开(对齐旧 blank) */
  blank?: boolean
  /** 悬浮提示(对齐旧 tooltip) */
  tooltip?: string
  /** 子菜单(老结构递归) */
  children?: PortalMenu[]
  /** 异步子菜单数据地址(旧 dataUrl, 本阶段保留字段, 暂不自动拉取) */
  dataUrl?: string
  /** 是否异步加载(旧 asyn) */
  asyn?: boolean
  /** 是否在门户内容区以 iframe 内嵌打开(自定义页面); 缺省按 url 形态自动判断 */
  embed?: boolean
}

/** 归一化后的运行时菜单结构(老系统 topBar + accordion; flat 为旧扁平数组兼容) */
export interface NormalizedPortalMenu {
  /** 顶部工具栏按钮(老 topBar.children) */
  topBar: PortalMenu[]
  /** 左侧手风琴分类树(老 accordion) */
  accordion: PortalMenu[]
  /** 旧版扁平菜单(阶段9b-6 数组结构), 非空时 PortalLayout 按扁平渲染 */
  flat: PortalMenu[]
}

/** 节点运行时门户配置(对应后端 node_portal_config 表) */
export interface NodePortalConfig {
  id?: string
  /** 所属节点雪花主键(字符串, 防 JS 精度丢失) */
  nodeId: string
  nodeCode?: string
  /** 运行时菜单 JSON 字符串(老结构对象或旧扁平数组) */
  menuJson?: string
  /** 欢迎页地址(内部路径或外链) */
  welcomeUrl?: string
  /** 头部注入片段(style/link) */
  headInject?: string
  /** 主体注入片段(HTML/script) */
  bodyInject?: string
  /** 更新日志 JSON */
  changelogJson?: string
  status?: number
  remark?: string
}

/** 运行时门户读取当前节点配置(登录即可, 供 PortalLayout/欢迎页渲染) */
export const getPortalConfigApi = (nodeId: string | number) =>
  request.get('/portal/config', { params: { nodeId } })

/** 设计时回显指定节点的门户配置(需 system:node:list) */
export const getNodePortalApi = (nodeId: string | number) =>
  request.get(`/system/node-portal/${nodeId}`)

/** 设计时保存节点门户配置(需 system:node:edit, 按 nodeId upsert) */
export const saveNodePortalApi = (data: NodePortalConfig) =>
  request.put('/system/node-portal', data)

/** 取菜单显示名(title 优先, 回退 text) */
export function menuTitle(m: PortalMenu): string {
  return m.title || m.text || '未命名菜单'
}

/** 取菜单跳转目标(path 优先, 回退 url) */
export function menuTarget(m: PortalMenu): string {
  return m.path || m.url || ''
}

/**
 * 把后端 menuJson 归一化为 topBar/accordion/flat 三部分。
 * - 数组: 阶段9b-6 旧扁平模型 -> flat;
 * - 对象: 老系统 { topBar:{children}, accordion:[...] } -> topBar/accordion;
 * - 非法 JSON / 空: 返回全空结构(调用方走内置默认)。
 */
export function normalizePortalMenuJson(raw?: string | null): NormalizedPortalMenu {
  const empty: NormalizedPortalMenu = { topBar: [], accordion: [], flat: [] }
  if (!raw) return empty
  let data: any
  try {
    data = JSON.parse(raw)
  } catch {
    return empty
  }
  if (Array.isArray(data)) {
    return { topBar: [], accordion: [], flat: data as PortalMenu[] }
  }
  if (data && typeof data === 'object') {
    const topBar = Array.isArray(data.topBar?.children) ? (data.topBar.children as PortalMenu[]) : []
    const accordion = Array.isArray(data.accordion) ? (data.accordion as PortalMenu[]) : []
    return { topBar, accordion, flat: [] }
  }
  return empty
}

/** 递归收集所有叶子菜单(供工作台卡片网格使用, 兼容 accordion 嵌套与旧 flat) */
export function flattenPortalMenus(norm: NormalizedPortalMenu): PortalMenu[] {
  const out: PortalMenu[] = []
  const walk = (list: PortalMenu[]) => {
    for (const m of list || []) {
      if (m.children && m.children.length) {
        walk(m.children)
      } else if (menuTarget(m)) {
        out.push(m)
      }
    }
  }
  walk(norm.topBar)
  walk(norm.accordion)
  walk(norm.flat)
  return out
}
