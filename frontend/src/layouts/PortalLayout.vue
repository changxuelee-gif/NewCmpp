<template>
  <!-- 运行时门户布局: 对齐旧 /runtime/index.jhtml?nodeId= 业务操作人员外壳 (licx 2026-12 阶段9b-6; 阶段15 菜单配置驱动; 阶段17 动态菜单/固定功能分区) -->
  <div class="portal-layout">
    <div class="portal-bg"></div>
    <el-container class="portal-shell">
      <!-- 左侧栏: 上部=当前节点 menuJson 动态菜单(配置驱动, 非代码写死); 下部=系统固定功能区(不随节点配置变化) -->
      <el-aside :width="collapsed ? '64px' : '236px'" class="portal-sidebar">
        <div class="portal-logo">
          <span class="logo-mark">P</span>
          <span v-show="!collapsed" class="logo-text">CMPP 运行时门户</span>
        </div>
        <div v-show="!collapsed" class="portal-node-chip">
          <el-tag :type="currentNode?.env === 'prod' ? 'danger' : 'info'" size="small" effect="dark">
            {{ currentNode?.env || '节点' }}
          </el-tag>
          <div class="node-name" :title="currentNode?.nodeName">{{ currentNode?.nodeName || '未选择节点' }}</div>
          <div class="node-code">节点编码 {{ currentNode?.nodeCode || '—' }}</div>
        </div>

        <!-- ① 节点动态菜单: 完全来自当前节点 node_portal_config.menuJson(老结构 accordion 递归 / 旧扁平数组 / topBar 另渲染于顶栏) -->
        <div class="portal-dynamic">
          <div v-show="!collapsed" class="side-section-title">
            <el-icon><Menu /></el-icon><span>节点功能菜单</span>
          </div>
          <el-menu
            :default-active="activeMenu"
            :collapse="collapsed"
            :collapse-transition="false"
            class="portal-menu"
            @select="onMenuSelect"
          >
            <!-- 旧版扁平菜单(阶段9b-6 数组结构) -->
            <template v-if="norm.flat.length">
              <el-menu-item v-for="m in norm.flat" :key="m.key || m.path" :index="m.path">
                <el-icon><component :is="m.icon || 'Menu'" /></el-icon>
                <span>{{ m.title }}</span>
              </el-menu-item>
            </template>
            <!-- 老系统 accordion 手风琴递归菜单(topBar 另渲染于顶栏) -->
            <template v-else-if="norm.accordion.length">
              <PortalMenuTree v-for="(g, i) in norm.accordion" :key="g.title || g.text || i" :menu="g" />
            </template>
            <!-- 节点未配置菜单: 不塞任何系统固定项冒充节点菜单, 仅给空态引导 -->
            <el-menu-item v-else index="__empty__" disabled>
              <el-icon><Menu /></el-icon>
              <span>该节点暂无配置菜单</span>
            </el-menu-item>
          </el-menu>
          <div v-show="!collapsed && !norm.flat.length && !norm.accordion.length" class="dynamic-empty-tip">
            可在「节点列表 → 运行时配置」维护该节点的运行时菜单；下方为系统固定功能。
          </div>
        </div>

        <!-- ② 系统固定功能区: 运行时内置页与全局操作, 所有节点通用, 不依赖节点 menuJson (阶段17 从动态菜单剥离) -->
        <div class="portal-fixed-foot">
          <div v-show="!collapsed" class="side-section-title fixed-title">
            <el-icon><Grid /></el-icon><span>系统功能</span>
          </div>
          <el-menu
            :default-active="activeFixed"
            :collapse="collapsed"
            :collapse-transition="false"
            class="fixed-menu"
            @select="onFixedSelect"
          >
            <el-menu-item index="/runtime/home">
              <el-icon><HomeFilled /></el-icon>
              <span>运行工作台</span>
            </el-menu-item>
            <el-menu-item index="/runtime/todo">
              <el-icon><Bell /></el-icon>
              <span>待办审批</span>
            </el-menu-item>
            <el-menu-item index="/runtime/message">
              <el-icon><ChatDotRound /></el-icon>
              <span>站内消息</span>
            </el-menu-item>
            <el-menu-item index="/runtime/search">
              <el-icon><Search /></el-icon>
              <span>运行时搜索</span>
            </el-menu-item>
            <!-- 阶段18a: 运行时资源中心(对齐旧 runtime/resource, 登录即可, 节点授权后端兜底) -->
            <el-menu-item index="/runtime/resource">
              <el-icon><FolderOpened /></el-icon>
              <span>资源中心</span>
            </el-menu-item>
            <!-- 阶段18b: 运行时脚本执行日志(对齐旧 runtime/script/searchlog.ftl) -->
            <el-menu-item index="/runtime/script-log">
              <el-icon><Document /></el-icon>
              <span>脚本日志</span>
            </el-menu-item>
            <el-menu-item index="/nodes">
              <el-icon><Grid /></el-icon>
              <span>节点列表</span>
            </el-menu-item>
            <el-menu-item v-if="canDesign" index="/dashboard">
              <el-icon><Setting /></el-icon>
              <span>返回设计时</span>
            </el-menu-item>
            <el-menu-item index="__logout__" class="fixed-logout">
              <el-icon><SwitchButton /></el-icon>
              <span>退出登录</span>
            </el-menu-item>
          </el-menu>
        </div>
      </el-aside>

      <el-container>
        <el-header class="portal-header">
          <div class="ph-left">
            <el-icon class="collapse-btn" @click="collapsed = !collapsed">
              <Fold v-if="!collapsed" /><Expand v-else />
            </el-icon>
            <span class="ph-title">{{ route.meta.title || '运行时门户' }}</span>
            <!-- 老系统 topBar 顶部工具栏按钮(节点配置驱动, 属动态区) -->
            <div v-if="norm.topBar.length" class="ph-topbar">
              <el-button
                v-for="(b, i) in norm.topBar"
                :key="b.key || b.url || b.text || i"
                size="small"
                text
                class="topbar-btn"
                @click="onMenuSelect(menuTarget(b))"
              >
                {{ menuTitle(b) }}
              </el-button>
            </div>
            <el-tag v-if="nodeStore.currentNodeId === '0'" type="warning" size="small" effect="plain">
              全部节点视角 · 业务操作请选择具体节点
            </el-tag>
          </div>
          <div class="ph-right">
            <el-select
              :model-value="nodeStore.currentNodeId"
              size="small"
              class="portal-node-switch"
              placeholder="选择运行节点"
              :loading="switching"
              @change="onSwitchNode"
            >
              <el-option v-for="o in nodeStore.switchOptions" :key="o.value" :label="o.label" :value="o.value" />
            </el-select>
            <el-dropdown @command="onUserCommand">
              <span class="ph-user">
                <el-avatar :size="30" :src="userStore.userInfo?.avatar">{{ avatarText }}</el-avatar>
                <span class="ph-uname">{{ userStore.userInfo?.cnName || userStore.userInfo?.username || '用户' }}</span>
                <el-icon><ArrowDown /></el-icon>
              </span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="nodes">
                    <el-icon><Grid /></el-icon>节点列表
                  </el-dropdown-item>
                  <el-dropdown-item v-if="canDesign" command="design">
                    <el-icon><Setting /></el-icon>返回设计时
                  </el-dropdown-item>
                  <el-dropdown-item command="logout" divided>
                    <el-icon><SwitchButton /></el-icon>退出登录
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </el-header>

        <el-main class="portal-main">
          <router-view v-slot="{ Component }">
            <transition name="portal-fade" mode="out-in">
              <component :is="Component" />
            </transition>
          </router-view>
        </el-main>
      </el-container>
    </el-container>

    <!-- 节点运行时注入: headInject(style/link) 与 bodyInject(HTML/script), 对齐旧 runtimeConfig 注入 -->
    <div class="portal-inject-head" v-html="config?.headInject || ''"></div>
    <div ref="bodyInjectRef" class="portal-inject-body" v-html="config?.bodyInject || ''"></div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  HomeFilled, Bell, ChatDotRound, Search, Grid, Setting, SwitchButton,
  Fold, Expand, ArrowDown, Menu, FolderOpened, Document
} from '@element-plus/icons-vue'
import { useNodeStore } from '@/stores/node'
import { useUserStore } from '@/stores/user'
import {
  getPortalConfigApi,
  normalizePortalMenuJson,
  menuTitle,
  menuTarget,
  type NodePortalConfig,
  type NormalizedPortalMenu,
  type PortalMenu
} from '@/api/portal'
import { openPortalMenu } from '@/utils/portal'
import PortalMenuTree from '@/components/PortalMenuTree.vue'

// 运行时门户主布局 (licx 2026-12 阶段9b-6; 阶段15 对齐旧 runtime/index.ftl 菜单驱动; 阶段17 动态菜单与系统固定功能分区)
const route = useRoute()
const router = useRouter()
const nodeStore = useNodeStore()
const userStore = useUserStore()

const collapsed = ref(false)
const switching = ref(false)
const config = ref<NodePortalConfig | null>(null)
const norm = ref<NormalizedPortalMenu>({ topBar: [], accordion: [], flat: [] })
const bodyInjectRef = ref<HTMLElement>()

const currentNode = computed(() => nodeStore.currentNode)
const avatarText = computed(() =>
  (userStore.userInfo?.cnName || userStore.userInfo?.username || 'U').slice(0, 1).toUpperCase()
)
// 仅具备设计时工作台权限的用户显示"设计时"入口(纯业务运行时用户如 demo_ops 不展示死链)
const canDesign = computed(() => {
  const p = userStore.permissions || []
  return p.includes('*') || p.includes('dashboard:view')
})
// 动态菜单高亮: 工作台子页高亮第一项(/runtime 菜单 path 规范化到 /runtime/home); 填报详情归一到表单列表
const activeMenu = computed(() => {
  const p = route.path
  if (p.startsWith('/runtime/home')) return '/runtime'
  if (p.startsWith('/runtime/form/fill')) return '/runtime/form'
  if (p.startsWith('/runtime/frame')) return ''
  return p
})
// 固定功能区高亮: 仅匹配系统内置运行时页与全局路由, 其余业务页不强行高亮
const activeFixed = computed(() => {
  const p = route.path
  if (p === '/runtime/home' || p === '/runtime') return '/runtime/home'
  if (p.startsWith('/runtime/todo')) return '/runtime/todo'
  if (p.startsWith('/runtime/message')) return '/runtime/message'
  if (p.startsWith('/runtime/search')) return '/runtime/search'
  if (p.startsWith('/runtime/resource')) return '/runtime/resource'
  if (p.startsWith('/runtime/script-log')) return '/runtime/script-log'
  if (p === '/nodes') return '/nodes'
  if (p.startsWith('/dashboard')) return '/dashboard'
  return ''
})

/** 递归建立 菜单 index(path/url) -> 菜单对象 映射, 供 el-menu @select 反查 */
const menuByIndex = computed(() => {
  const map = new Map<string, PortalMenu>()
  const walk = (list: PortalMenu[]) => {
    for (const m of list || []) {
      const t = menuTarget(m)
      if (t) map.set(t, m)
      if (m.children?.length) walk(m.children)
    }
  }
  walk(norm.value.topBar)
  walk(norm.value.accordion)
  walk(norm.value.flat)
  return map
})

/** 加载当前节点运行时门户配置并解析菜单(兼容老结构与旧扁平数组) */
async function loadConfig() {
  const nodeId = nodeStore.currentNodeId || '0'
  try {
    const res = await getPortalConfigApi(nodeId)
    config.value = res.data
    norm.value = normalizePortalMenuJson(res.data?.menuJson)
    await nextTick()
    runBodyInjectScripts()
  } catch (e: any) {
    ElMessage.error('门户配置加载失败: ' + (e?.message || ''))
  }
}

/** bodyInject 中通过 v-html 插入的 <script> 不会自动执行, 这里重建 script 节点使其生效(管理员可信配置) */
function runBodyInjectScripts() {
  const root = bodyInjectRef.value
  if (!root) return
  root.querySelectorAll('script').forEach((old) => {
    const s = document.createElement('script')
    for (const a of Array.from(old.attributes)) s.setAttribute(a.name, a.value)
    s.textContent = old.textContent || ''
    old.replaceWith(s)
  })
}

/** 挂载时: 初始化节点上下文 -> URL ?nodeId= 优先同步(对齐旧 runtime/index.jhtml?nodeId=) -> 加载门户配置 */
onMounted(async () => {
  if (!userStore.userInfo) {
    try {
      await userStore.fetchUserInfo()
    } catch {
      // 401 拦截器处理
    }
  }
  await nodeStore.init()
  const qn = route.query.nodeId ? String(route.query.nodeId) : ''
  if (qn && qn !== nodeStore.currentNodeId && nodeStore.switchOptions.some((o) => o.value === qn)) {
    try {
      await nodeStore.switchNode(qn)
    } catch {
      // 无授权/非法节点时保留会话当前节点, 由后端接口兜底鉴权
    }
  }
  await loadConfig()
})

// 顶部切换节点后局部重载门户配置(运行时门户内不整页刷新, 保持操作连贯); 同步 URL query
watch(
  () => nodeStore.currentNodeId,
  () => loadConfig()
)

async function onSwitchNode(value: string | number) {
  const target = String(value)
  if (target === nodeStore.currentNodeId) return
  switching.value = true
  try {
    await nodeStore.switchNode(target)
    ElMessage.success('已切换运行节点')
    router.replace({ query: { ...route.query, nodeId: target } })
    await loadConfig()
  } catch (e: any) {
    ElMessage.error(e?.message || '节点切换失败')
  } finally {
    switching.value = false
  }
}

/** 节点动态菜单点击: 反查 menuJson 菜单对象, 走统一门户导航(外链/iframe/内部路由) */
function onMenuSelect(index: string) {
  const menu = menuByIndex.value.get(index)
  if (menu) {
    openPortalMenu(router, menu, nodeStore.currentNodeId)
  } else if (index && index !== '__empty__') {
    // 兜底: 直接把 index 当目标地址
    openPortalMenu(router, { title: index, path: index }, nodeStore.currentNodeId)
  }
}

/** 系统固定功能区点击: 全部为内部固定路由/全局动作, 不经过节点 menuJson */
function onFixedSelect(index: string) {
  if (index === '__logout__') {
    onUserCommand('logout')
    return
  }
  if (index === '/nodes') {
    goNodeEntry()
    return
  }
  if (index === '/dashboard') {
    goDesign()
    return
  }
  if (index.startsWith('/runtime/')) {
    // 固定运行时页保持当前节点上下文
    router.push({ path: index, query: { ...route.query, nodeId: nodeStore.currentNodeId } })
  }
}

function goNodeEntry() {
  router.push('/nodes')
}

function goDesign() {
  router.push({ path: '/dashboard', query: { nodeId: nodeStore.currentNodeId } })
}

async function onUserCommand(command: string) {
  if (command === 'logout') {
    // 对齐旧 runtime/index.ftl 退出二次确认
    try {
      await ElMessageBox.confirm('确定要退出登录吗？', '退出确认', {
        confirmButtonText: '退出',
        cancelButtonText: '取消',
        type: 'warning'
      })
    } catch {
      return
    }
    await userStore.logout()
    router.push('/login')
  } else if (command === 'design') {
    goDesign()
  } else if (command === 'nodes') {
    goNodeEntry()
  }
}
</script>

<style scoped>
.portal-layout {
  position: relative;
  min-height: 100vh;
  overflow: hidden;
  background: linear-gradient(135deg, #0b1f3a 0%, #123a6b 45%, #0e7490 100%);
}
.portal-bg {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 15% 18%, rgba(56, 189, 248, 0.25), transparent 42%),
    radial-gradient(circle at 86% 82%, rgba(99, 102, 241, 0.22), transparent 44%);
  pointer-events: none;
}
.portal-shell {
  position: relative;
  z-index: 1;
  min-height: 100vh;
}
.portal-sidebar {
  background: rgba(9, 24, 46, 0.72);
  backdrop-filter: blur(18px);
  border-right: 1px solid rgba(148, 197, 255, 0.14);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.portal-logo {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 16px;
  color: #fff;
  flex-shrink: 0;
}
.logo-mark {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: linear-gradient(135deg, #38bdf8, #6366f1);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 800;
  color: #fff;
}
.logo-text {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.5px;
}
.portal-node-chip {
  margin: 4px 12px 10px;
  padding: 10px 12px;
  border-radius: 12px;
  background: rgba(56, 189, 248, 0.1);
  border: 1px solid rgba(125, 211, 252, 0.22);
  flex-shrink: 0;
}
.node-name {
  color: #e2f1ff;
  font-size: 13px;
  font-weight: 600;
  margin-top: 6px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.node-code {
  color: #7dd3fc;
  font-size: 11.5px;
  margin-top: 2px;
}
/* ① 节点动态菜单区: 占据中部剩余空间并独立滚动 */
.portal-dynamic {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.side-section-title {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 18px 4px;
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 1px;
  color: #7fa8d8;
  text-transform: uppercase;
  flex-shrink: 0;
}
.portal-menu {
  --el-menu-bg-color: transparent;
  --el-menu-text-color: #c7d8ee;
  --el-menu-hover-bg-color: rgba(125, 211, 252, 0.12);
  --el-menu-active-color: #ffffff;
  border-right: none;
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
}
.portal-menu :deep(.el-menu-item) {
  border-radius: 10px;
  margin: 2px 10px;
}
.portal-menu :deep(.el-sub-menu__title) {
  border-radius: 10px;
  margin: 2px 10px;
}
.portal-menu :deep(.el-menu-item.is-active) {
  background: linear-gradient(90deg, rgba(56, 189, 248, 0.28), rgba(99, 102, 241, 0.18));
  color: #fff;
}
.dynamic-empty-tip {
  padding: 4px 18px 10px;
  font-size: 11.5px;
  line-height: 1.7;
  color: #6f93c0;
}
/* ② 系统固定功能区: 钉在侧边栏底部, 与动态菜单以分隔线区分 */
.portal-fixed-foot {
  flex-shrink: 0;
  border-top: 1px solid rgba(148, 197, 255, 0.16);
  background: rgba(7, 20, 40, 0.55);
  padding-bottom: 10px;
}
.fixed-title {
  padding-top: 10px;
  color: #8fb6e6;
}
.fixed-menu {
  --el-menu-bg-color: transparent;
  --el-menu-text-color: #b9cde8;
  --el-menu-hover-bg-color: rgba(125, 211, 252, 0.12);
  --el-menu-active-color: #ffffff;
  border-right: none;
}
.fixed-menu :deep(.el-menu-item) {
  border-radius: 10px;
  margin: 2px 10px;
  height: 42px;
  line-height: 42px;
}
.fixed-menu :deep(.el-menu-item.is-active) {
  background: linear-gradient(90deg, rgba(56, 189, 248, 0.24), rgba(99, 102, 241, 0.16));
  color: #fff;
}
.fixed-logout {
  color: #f0a3a3 !important;
}
.fixed-logout:hover {
  background: rgba(248, 113, 113, 0.14) !important;
}
.portal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: rgba(255, 255, 255, 0.84);
  backdrop-filter: blur(16px);
  border-bottom: 1px solid rgba(15, 42, 80, 0.08);
  gap: 12px;
}
.ph-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}
.ph-title {
  font-size: 16px;
  font-weight: 700;
  color: #0f2748;
  white-space: nowrap;
}
.ph-topbar {
  display: flex;
  align-items: center;
  gap: 4px;
  overflow-x: auto;
}
.topbar-btn {
  color: #2f6fb8;
  font-weight: 600;
}
.ph-right {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}
.portal-node-switch {
  width: 200px;
}
.ph-user {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
}
.ph-uname {
  font-size: 13.5px;
  color: #1e293b;
}
.portal-main {
  padding: 20px;
}
/* headInject 的 <style> 即使容器隐藏也会生效; bodyInject 零尺寸隐藏但保留脚本执行环境 */
.portal-inject-head {
  display: none;
}
.portal-inject-body {
  position: absolute;
  width: 0;
  height: 0;
  overflow: hidden;
}
.portal-fade-enter-active,
.portal-fade-leave-active {
  transition: opacity 0.18s ease;
}
.portal-fade-enter-from,
.portal-fade-leave-to {
  opacity: 0;
}
</style>
