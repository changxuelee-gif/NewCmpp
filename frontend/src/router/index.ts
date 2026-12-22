import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useUserStore } from '@/stores/user'

// CMPP 前端路由 (licx 2026-12)
// 阶段1 使用静态路由 + 登录守卫; 阶段2 改为后端菜单驱动的动态路由(meta.perms 鉴权)。
// 阶段9b-6b-2: 主路由补 meta.perms, 全局守卫在登录态下加载用户信息并做前端菜单/路由级权限校验;
// 后端 @SaCheckPermission 仍是最终安全防线, 前端过滤仅为体验一致(隐藏无权限入口)。
const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { public: true, title: '登录' }
  },
  // 阶段15: 根域名先进入节点选择页(对齐旧 cmpp_web index.ftl 节点列表), 再选设计时/运行时并带 nodeId 跳转
  {
    path: '/nodes',
    name: 'NodeEntry',
    component: () => import('@/views/portal/node-entry.vue'),
    meta: { title: '选择节点' }
  },
  {
    path: '/',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: '/nodes',
    children: [
      { path: 'dashboard', name: 'Dashboard', component: () => import('@/views/dashboard/index.vue'), meta: { title: '工作台', icon: 'Odometer', perms: 'dashboard:view' } },
      { path: 'system/user', name: 'SysUser', component: () => import('@/views/system/user/index.vue'), meta: { title: '用户管理', icon: 'User', perms: 'system:user:list' } },
      { path: 'system/role', name: 'SysRole', component: () => import('@/views/system/role/index.vue'), meta: { title: '角色管理', icon: 'UserFilled', perms: 'system:role:list' } },
      { path: 'system/node', name: 'SysNode', component: () => import('@/views/system/node/index.vue'), meta: { title: '节点环境', icon: 'Connection', perms: 'system:node:list' } },
      // 阶段4: 菜单管理 / 操作日志 / 登录日志 / 在线用户
      { path: 'system/menu', name: 'SysMenu', component: () => import('@/views/system/menu/index.vue'), meta: { title: '菜单管理', icon: 'Menu', perms: 'system:menu:list' } },
      { path: 'system/operlog', name: 'SysOperLog', component: () => import('@/views/system/operlog/index.vue'), meta: { title: '操作日志', icon: 'Document', perms: 'system:operlog:list' } },
      { path: 'system/loginlog', name: 'SysLoginLog', component: () => import('@/views/system/loginlog/index.vue'), meta: { title: '登录日志', icon: 'Key', perms: 'system:loginlog:list' } },
      { path: 'system/online', name: 'SysOnline', component: () => import('@/views/system/online/index.vue'), meta: { title: '在线用户', icon: 'Monitor', perms: 'system:online:list' } },
      // 阶段9b-6b: 用户组(对齐旧 cmpp_group/cmpp_user_group)
      { path: 'system/user-group', name: 'SysUserGroup', component: () => import('@/views/system/user-group/index.vue'), meta: { title: '用户组管理', icon: 'Avatar', perms: 'system:group:list' } },
      { path: 'form', name: 'FormEngine', component: () => import('@/views/form/index.vue'), meta: { title: '表单引擎', icon: 'Tickets', perms: 'form:def:list' } },
      // 阶段2: 表单设计器/动态填报/数据列表(隐藏路由, 从表单列表进入, 不占侧边菜单; 后端按按钮权限鉴权)
      { path: 'form/designer/:id', name: 'FormDesigner', component: () => import('@/views/form/designer.vue'), meta: { title: '表单设计器', hidden: true } },
      { path: 'form/fill/:id', name: 'FormFill', component: () => import('@/views/form/fill.vue'), meta: { title: '表单填报', hidden: true } },
      { path: 'form/data/:id', name: 'FormData', component: () => import('@/views/form/data.vue'), meta: { title: '表单数据', hidden: true } },
      // 阶段13b XList 列表视图设计时(旧 develop/xlist 设计器, 复用表单设计权限)
      { path: 'develop/xlist', name: 'DevelopXList', component: () => import('@/views/develop/xlist/index.vue'), meta: { title: '列表视图设计', icon: 'List', perms: 'form:def:list' } },
      { path: 'content', name: 'Content', component: () => import('@/views/content/index.vue'), meta: { title: '内容管理', icon: 'Document', perms: 'content:list' } },
      // 阶段9b-2: 资源库(文件夹树 + 文件管理 + 旧资源迁移)
      { path: 'resource', name: 'ResourceLibrary', component: () => import('@/views/resource/index.vue'), meta: { title: '资源库', icon: 'FolderOpened', perms: 'resource:file:list' } },
      // 阶段2: 审核工作流(流程定义/待办审批/实例监控)
      { path: 'workflow/definition', name: 'WfDefinition', component: () => import('@/views/workflow/definition.vue'), meta: { title: '流程定义', icon: 'Share', perms: 'workflow:def:list' } },
      { path: 'workflow/designer/:key?', name: 'WfDesigner', component: () => import('@/views/workflow/designer.vue'), meta: { title: '流程设计器', hidden: true } },
      { path: 'workflow/todo', name: 'WfTodo', component: () => import('@/views/workflow/todo.vue'), meta: { title: '待办审批', icon: 'Bell', perms: 'workflow:task:todo' } },
      { path: 'workflow/instance', name: 'WfInstance', component: () => import('@/views/workflow/instance.vue'), meta: { title: '流程实例', icon: 'List', perms: 'workflow:instance:list' } },
      // 阶段14d: 工作流插件运行状态(对齐旧 PluginStatusMapper/queryPluginStatus + switch/condition 脚本插件)
      { path: 'workflow/plugin-status', name: 'WfPluginStatus', component: () => import('@/views/workflow/plugin-status/index.vue'), meta: { title: '插件运行状态', icon: 'Monitor', perms: 'workflow:instance:list' } },
      // 阶段6: 旧 CMPP 工作流迁移归档(旧流程定义/调度任务/异步任务/附属归档)
      { path: 'workflow/legacy', name: 'WfLegacy', component: () => import('@/views/workflow/legacy.vue'), meta: { title: '旧流程迁移', icon: 'Files', perms: 'workflow:legacy:list' } },
      // 阶段7: 脚本引擎(脚本管理/编辑器/调试控制台/插件中心)
      { path: 'script/index', name: 'ScriptIndex', component: () => import('@/views/script/index.vue'), meta: { title: '脚本管理', icon: 'Document', perms: 'script:def:list' } },
      { path: 'script/editor/:id?', name: 'ScriptEditor', component: () => import('@/views/script/editor.vue'), meta: { title: '脚本编辑器', hidden: true } },
      { path: 'script/debug', name: 'ScriptDebug', component: () => import('@/views/script/debug.vue'), meta: { title: '脚本调试', icon: 'VideoPlay', perms: 'script:exec:run' } },
      // 阶段18c-1: 脚本线程管理(对齐老 develop/script/scriptThreadMgr 列表/停止/详情; 复用调试运行权限)
      { path: 'script/thread', name: 'ScriptThread', component: () => import('@/views/script/thread.vue'), meta: { title: '脚本线程', icon: 'Monitor', perms: 'script:exec:run' } },
      { path: 'script/plugin', name: 'ScriptPlugin', component: () => import('@/views/script/plugin.vue'), meta: { title: '插件中心', icon: 'Grid', perms: 'script:plugin:list' } },
      // 阶段8: 动态发布(模板管理/页面管理/发布监控)
      { path: 'publish/template', name: 'PublishTemplate', component: () => import('@/views/publish/template.vue'), meta: { title: '模板管理', icon: 'Document', perms: 'publish:page:list' } },
      { path: 'publish/page', name: 'PublishPage', component: () => import('@/views/publish/page.vue'), meta: { title: '页面管理', icon: 'Files', perms: 'publish:page:manage' } },
      { path: 'publish/monitor', name: 'PublishMonitor', component: () => import('@/views/publish/monitor.vue'), meta: { title: '发布监控', icon: 'DataLine', perms: 'publish:monitor:view' } },
      // 阶段9a: 平台支撑(定时任务调度中心 / 监控指标时序)
      { path: 'platform/schedule', name: 'PlatformSchedule', component: () => import('@/views/schedule/task.vue'), meta: { title: '定时任务', icon: 'Timer', perms: 'schedule:task:list' } },
      { path: 'platform/metric', name: 'PlatformMetric', component: () => import('@/views/monitor/metric.vue'), meta: { title: '监控指标', icon: 'DataLine', perms: 'schedule:monitor:view' } },
      // 阶段9b-1: 站内消息/公告
      { path: 'platform/message', name: 'PlatformMessage', component: () => import('@/views/message/notice.vue'), meta: { title: '站内消息', icon: 'Bell', perms: 'message:list' } },
      // 阶段9b-3: 开放接口(旧 cmpp_interface 元数据/脚本模板/调用审计/运行时)
      { path: 'openapi/interface', name: 'OpenInterface', component: () => import('@/views/openapi/interface/index.vue'), meta: { title: '开放接口', icon: 'Connection', perms: 'open:interface:list' } },
      // 阶段14a: 应用凭证(签名鉴权商用增强, 旧系统无) + 字段适配器(保真旧 XAdapter/AdapterService)
      { path: 'openapi/credential', name: 'OpenAppCredential', component: () => import('@/views/openapi/credential/index.vue'), meta: { title: '应用凭证', icon: 'Key', perms: 'open:interface:list' } },
      { path: 'openapi/adapter', name: 'OpenFieldAdapter', component: () => import('@/views/openapi/adapter/index.vue'), meta: { title: '字段适配器', icon: 'Switch', perms: 'open:interface:list' } },
      // 阶段14b: 旧 DataProvider 通用数据查询兼容 + 旧 Proxy 服务端代理安全重建
      { path: 'openapi/dataprovider', name: 'OpenDataProvider', component: () => import('@/views/openapi/dataprovider/index.vue'), meta: { title: '数据提供者', icon: 'Grid', perms: 'open:interface:list' } },
      { path: 'openapi/proxy', name: 'OpenProxy', component: () => import('@/views/openapi/proxy/index.vue'), meta: { title: '服务端代理', icon: 'Promotion', perms: 'open:interface:list' } },
      // 阶段9b-4: 数据订阅(数据源/订阅/推送审计/数据回放; 对齐旧 cmpp_source/cmpp_source_subscribe)
      { path: 'platform/subscription', name: 'PlatformSubscription', component: () => import('@/views/subscription/source/index.vue'), meta: { title: '数据订阅', icon: 'Promotion', perms: 'sub:source:list' } },
      // 阶段9b-5a: 搜索索引管理(旧 NewSearchAction/SearchHelper; 本地索引引擎, Solr 留阶段10)
      { path: 'platform/search', name: 'PlatformSearch', component: () => import('@/views/search/index.vue'), meta: { title: '搜索索引', icon: 'Search', perms: 'search:index:list' } }
    ]
  },
  // 阶段9b-6 运行时门户(业务操作人员): 独立布局 PortalLayout, 菜单/欢迎页/头尾注入来自节点门户配置
  // 页面路由用 /runtime 对齐旧系统运行时命名空间; 与阶段8 后端匿名发布 /portal/render 区分, 避免代理冲突
  // 运行时业务页登录即可访问(不挂设计时功能权限), 业务级权限在运行时接口内细化(9b-6b-2b)
  {
    path: '/runtime',
    component: () => import('@/layouts/PortalLayout.vue'),
    children: [
      { path: '', redirect: '/runtime/home' },
      { path: 'home', name: 'PortalHome', component: () => import('@/views/portal/home.vue'), meta: { title: '运行工作台' } },
      // 阶段9b-6b-2b: 运行时业务页(业务人员登录即可, 不挂设计时 meta.perms; 后端 /portal/runtime 节点授权兜底)
      { path: 'form', name: 'PortalForm', component: () => import('@/views/portal/runtime/form.vue'), meta: { title: '表单填报' } },
      { path: 'form/fill/:id', name: 'PortalFormFill', component: () => import('@/views/portal/runtime/form-fill.vue'), meta: { title: '表单填报' } },
      { path: 'todo', name: 'PortalTodo', component: () => import('@/views/portal/runtime/todo.vue'), meta: { title: '待办审批' } },
      { path: 'message', name: 'PortalMessage', component: () => import('@/views/portal/runtime/message.vue'), meta: { title: '站内消息' } },
      { path: 'search', name: 'PortalSearch', component: () => import('@/views/portal/runtime/search.vue'), meta: { title: '运行时搜索' } },
      // 阶段18a: 运行时资源中心(对齐旧 runtime/resource 操作链, 登录即可, 后端按节点授权)
      { path: 'resource', name: 'PortalResource', component: () => import('@/views/portal/runtime/resource.vue'), meta: { title: '资源中心' } },
      // 阶段18b: 运行时脚本执行日志(对齐旧 runtime/script/searchlog.ftl, 登录即可, 后端按节点授权)
      { path: 'script-log', name: 'PortalScriptLog', component: () => import('@/views/portal/runtime/script-log.vue'), meta: { title: '脚本日志' } },
      { path: 'page', name: 'PortalPage', component: () => import('@/views/portal/runtime/page.vue'), meta: { title: '发布页面' } },
      // 阶段15: 运行时菜单自定义页面 iframe 容器(对齐旧 centerTabPanel.addIframe)
      { path: 'frame', name: 'PortalFrame', component: () => import('@/views/portal/runtime/frame.vue'), meta: { title: '自定义页面' } },
      // 阶段13b XList 运行时列表(旧 runtime/xlist, 登录即可, 不挂设计时权限)
      { path: 'xlist', name: 'PortalXList', component: () => import('@/views/runtime/xlist/index.vue'), meta: { title: '列表视图' } },
      { path: ':menuKey', name: 'PortalMenu', component: () => import('@/views/portal/placeholder.vue'), meta: { title: '运行时菜单' } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 全局前置守卫: 未登录跳登录页; 已登录但用户信息未加载时先拉取; 再校验路由 meta.perms(前端体验层)
router.beforeEach(async (to) => {
  const token = localStorage.getItem('cmpp_token')
  if (to.meta.public) {
    return true
  }
  if (!token) {
    // 登录后回跳原目标(如 /nodes 或 /runtime/home?nodeId=...), 对齐旧系统 backurl 语义
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  const userStore = useUserStore()
  if (!userStore.userInfo) {
    try {
      await userStore.fetchUserInfo()
    } catch {
      // 401/会话失效: 清理并回登录页(request 拦截器也会处理)
      userStore.clear()
      return '/login'
    }
  }
  const needPerm = to.meta.perms as string | undefined
  if (needPerm && !userStore.permissions.includes('*') && !userStore.permissions.includes(needPerm)) {
    // 无该路由权限: 回到工作台(工作台本身登录即可, 且 editor 有 dashboard:view)
    return '/dashboard'
  }
  return true
})

export default router
