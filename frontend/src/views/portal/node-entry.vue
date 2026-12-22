<template>
  <!--
    根域名节点管理工作台(阶段16 全面对齐旧 cmpp_web index.ftl「CMPP_节点管理」)
    老系统根页操作链:
      顶部 tbar: 搜索节点(全拼/首字母) + 新建节点 + 欢迎用户(cmpp_cn) + 退出
      每张节点卡片:
        tbar: 节点配置(修改/查看) | 运行时配置 | 消息(发布消息)
        渲染工具条: 脚本管理 | 设计时配置
        bbar: 数据接口 | 设计时 | 运行时(split: 使用人数)
    新系统实现层: 现代 SPA 卡片 + 弹窗复用既有后端(/system/nodes、/system/node-portal、/messages、
    /system/online、/openapi、/script), 操作链/字段/权限语义保真; 高级七段环境可视化与数据源在 /system/node。
    开发者: licx 2026-12
  -->
  <div class="node-entry">
    <div class="entry-bg"></div>

    <!-- 顶部栏(对齐旧 index.ftl tbar 右侧: 用户信息 + 退出; 另保留节点环境管理高级入口) -->
    <header class="entry-header">
      <div class="brand">
        <span class="brand-mark">C</span>
        <div class="brand-text">
          <div class="brand-name">CMPP 内容管理与动态发布平台</div>
          <div class="brand-sub">节点管理工作台 · 选择节点进入设计时 / 运行时，或直接管理节点配置</div>
        </div>
      </div>
      <div class="header-right">
        <el-button v-if="canManageNode" size="small" plain @click="router.push('/system/node')">
          <el-icon><Connection /></el-icon>节点环境管理
        </el-button>
        <el-dropdown @command="onUserCommand">
          <span class="user-chip">
            <el-avatar :size="32" :src="userStore.userInfo?.avatar">{{ avatarText }}</el-avatar>
            <span class="user-name">欢迎您，{{ userStore.userInfo?.cnName || userStore.userInfo?.username || '用户' }}</span>
            <el-icon><ArrowDown /></el-icon>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="logout"><el-icon><SwitchButton /></el-icon>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>

    <main class="entry-main">
      <!-- 工具条(对齐旧 tbar: 搜索 + 新建节点) -->
      <div class="toolbar-card">
        <div class="toolbar-left">
          <el-input v-model="keyword" size="large" clearable class="search-input"
            placeholder="搜索节点名称 / 编码 / 旧ID / 域名 / 环境">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button v-if="canAddNode" type="primary" size="large" :icon="Plus" @click="openCreate">新建节点</el-button>
        </div>
        <div class="toolbar-right">
          <span class="result-count">共 {{ filteredNodes.length }} 个节点</span>
        </div>
      </div>

      <div v-loading="loading" class="node-grid">
        <div v-for="n in filteredNodes" :key="n.id" class="node-card" @click="enterRuntime(n)">
          <!-- 卡片头(对齐旧 panel title: 【节点nodeId】title) -->
          <div class="card-head">
            <div class="card-title" :title="`【节点${n.nodeCode || n.oldId || n.id}】${n.nodeName}`">
              <span class="title-prefix">【节点{{ n.nodeCode || n.oldId || n.id }}】</span>{{ n.nodeName || '未命名节点' }}
            </div>
            <el-tag :type="n.env === 'prod' ? 'danger' : n.env === 'test' ? 'warning' : 'info'" size="small" effect="dark">
              {{ envLabel(n.env) }}
            </el-tag>
          </div>
          <div class="card-domain" :title="n.domain">{{ n.domain || '未配置访问域名' }}</div>

          <!-- 主操作行(对齐旧 bbar: 设计时 / 运行时 split) -->
          <div class="card-primary" @click.stop>
            <el-button class="btn-design" size="default" @click="enterDesign(n)">
              <el-icon><Setting /></el-icon>设计时
            </el-button>
            <el-button type="primary" size="default" class="btn-runtime" @click="enterRuntime(n)">
              <el-icon><Grid /></el-icon>运行时
            </el-button>
            <el-dropdown trigger="click" @command="(c: string) => onRuntimeSplit(c, n)">
              <el-button type="primary" size="default" class="btn-split" :disabled="!canOnline">
                <el-icon><ArrowDown /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="online"><el-icon><User /></el-icon>使用人数</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>

          <!-- 管理操作行(对齐旧 tbar + render 工具条: 节点配置/运行时配置/消息/脚本/数据接口/设计时配置) -->
          <div class="card-manage" @click.stop>
            <el-dropdown v-if="canManageNode" trigger="click" @command="(c: string) => onNodeConfig(c, n)">
              <el-button link type="primary" size="small">
                <el-icon><Edit /></el-icon>节点配置<el-icon class="el-icon--right"><ArrowDown /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit">修改</el-dropdown-item>
                  <el-dropdown-item command="view">查看</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>

            <el-button v-if="canEditNode" link type="primary" size="small" @click="openRuntimeConfig(n)">
              <el-icon><Tools /></el-icon>运行时配置
            </el-button>

            <el-dropdown v-if="canMessage" trigger="click" @command="(c: string) => onMessage(c, n)">
              <el-button link type="primary" size="small">
                <el-icon><ChatDotRound /></el-icon>消息<el-icon class="el-icon--right"><ArrowDown /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="send">发布消息</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>

            <el-button v-if="canEditNode" link type="primary" size="small" @click="openDevelopConfig(n)">
              <el-icon><Monitor /></el-icon>设计时配置
            </el-button>

            <el-button v-if="canScript" link type="primary" size="small" @click="openExternal('/script/index', n)">
              <el-icon><Document /></el-icon>脚本管理
            </el-button>

            <el-button v-if="canOpenApi" link type="primary" size="small" @click="openExternal('/openapi/interface', n)">
              <el-icon><Connection /></el-icon>数据接口
            </el-button>
          </div>
        </div>

        <el-empty v-if="!loading && !filteredNodes.length" description="没有可进入的节点，请联系管理员授权节点" class="node-empty" />
      </div>
    </main>

    <!-- 节点配置(新建/修改/查看) -->
    <NodeEditDialog v-model:visible="editVisible" :mode="editMode" :node="editNode" @saved="onNodeSaved" />
    <!-- 运行时配置 -->
    <NodeRuntimeConfigDialog v-model:visible="rtVisible" :node="activeNode" @saved="onNodeSaved" />
    <!-- 发布消息 -->
    <NodeMessageDialog v-model:visible="msgVisible" :node="activeNode" />
    <!-- 设计时配置 -->
    <NodeDevelopConfigDialog v-model:visible="devVisible" :node="activeNode" @saved="onNodeSaved" />

    <!-- 使用人数(对齐旧 runtime/online!list 按节点在线统计) -->
    <el-dialog v-model="onlineVisible" :title="`运行时使用人数 · ${activeNode?.nodeName || ''}`" width="560px">
      <div v-loading="onlineLoading">
        <div class="online-summary">
          <div class="online-num">{{ onlineCount }}</div>
          <div class="online-label">当前切换到该节点的在线会话数</div>
        </div>
        <el-table :data="onlineRows" size="small" border stripe max-height="320">
          <el-table-column prop="username" label="登录账号" width="130" />
          <el-table-column prop="cnName" label="姓名" width="110">
            <template #default="{ row }">{{ row.cnName || '—' }}</template>
          </el-table-column>
          <el-table-column label="登录时间" min-width="170">
            <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
          </el-table-column>
          <el-table-column label="当前会话" width="80" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.current" type="success" size="small">本会话</el-tag>
            </template>
          </el-table-column>
        </el-table>
        <div class="online-note">
          口径说明：旧系统按运行时页面心跳(url=runtimeIndex_nodeId)统计使用人数；新系统基于 Sa-Token 会话中
          「当前节点上下文」聚合，未切换节点的会话不计入本节点。平台在线会话总数 {{ onlineTotal }}，
          其中未绑定节点上下文 {{ onlineUnbound }}。
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { useNodeStore } from '@/stores/node'
import { useUserStore } from '@/stores/user'
import { nodeDetail, onlineList } from '@/api/system'
import NodeEditDialog from './components/NodeEditDialog.vue'
import NodeRuntimeConfigDialog from './components/NodeRuntimeConfigDialog.vue'
import NodeMessageDialog from './components/NodeMessageDialog.vue'
import NodeDevelopConfigDialog from './components/NodeDevelopConfigDialog.vue'

// 根域名节点管理工作台(阶段16): 忠实旧 cmpp_web index.ftl 的节点卡片 + 全套节点管理操作。
const router = useRouter()
const nodeStore = useNodeStore()
const userStore = useUserStore()

const loading = ref(false)
const keyword = ref('')

const avatarText = computed(() =>
  (userStore.userInfo?.cnName || userStore.userInfo?.username || 'U').slice(0, 1).toUpperCase()
)

// ---------- 权限(前端按权限显隐; 写操作后端 @SaCheckPermission 兜底) ----------
const perms = computed<string[]>(() => userStore.permissions || [])
const has = (p: string) => perms.value.includes('*') || perms.value.includes(p)
const canManageNode = computed(() => has('system:node:list'))
const canAddNode = computed(() => has('system:node:add'))
const canEditNode = computed(() => has('system:node:edit'))
const canMessage = computed(() => has('message:add'))
const canScript = computed(() => has('script:def:list'))
const canOpenApi = computed(() => has('open:interface:list'))
const canOnline = computed(() => has('system:online:list'))

// 仅真实节点(排除 admin 的 '0' 全部视角), 按关键字过滤(老系统为拼音/首字母, 新系统 options 无拼音字段, 多字段模糊)
const filteredNodes = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return nodeStore.options
    .filter((n) => n.id && n.id !== '0')
    .filter((n) => {
      if (!kw) return true
      return [n.nodeName, n.nodeCode, n.oldId, n.domain, n.env]
        .filter(Boolean)
        .some((v) => String(v).toLowerCase().includes(kw))
    })
})

function envLabel(env?: string) {
  if (env === 'prod') return '生产'
  if (env === 'test') return '测试'
  if (env === 'dev') return '开发'
  return env || '节点'
}

// ---------- 双态跳转(对齐旧 window.open develop/index.jhtml / runtime/index.jhtml?nodeId=) ----------
function enterDesign(n: { id: string }) {
  router.push({ path: '/dashboard', query: { nodeId: n.id } })
}
function enterRuntime(n: { id: string }) {
  router.push({ path: '/runtime/home', query: { nodeId: n.id } })
}
// 数据接口/脚本管理: 旧系统 window.open 新窗口打开设计时子页, 新系统带 nodeId 新窗口打开对应路由
function openExternal(path: string, n: { id: string }) {
  const href = router.resolve({ path, query: { nodeId: n.id } }).href
  window.open(href, '_blank', 'noopener')
}

// ---------- 节点配置(新建/修改/查看) ----------
const editVisible = ref(false)
const editMode = ref<'create' | 'edit' | 'view'>('create')
const editNode = ref<Record<string, any> | null>(null)

function openCreate() {
  editMode.value = 'create'
  editNode.value = null
  editVisible.value = true
}
async function openNodeEdit(n: Record<string, any>, mode: 'edit' | 'view') {
  // 卡片 options 是简要信息, 修改/查看需拉详情(七段 JSON/developWelcomeUrl)
  try {
    const res: any = await nodeDetail(n.id)
    editNode.value = res.data || n
  } catch {
    editNode.value = n
  }
  editMode.value = mode
  editVisible.value = true
}
function onNodeConfig(command: string, n: Record<string, any>) {
  if (command === 'edit') openNodeEdit(n, 'edit')
  else if (command === 'view') openNodeEdit(n, 'view')
}
async function onNodeSaved() {
  await nodeStore.init()
}

// ---------- 运行时配置 ----------
const rtVisible = ref(false)
const activeNode = ref<Record<string, any> | null>(null)
function openRuntimeConfig(n: Record<string, any>) {
  activeNode.value = n
  rtVisible.value = true
}

// ---------- 消息 ----------
const msgVisible = ref(false)
function onMessage(command: string, n: Record<string, any>) {
  if (command === 'send') {
    activeNode.value = n
    msgVisible.value = true
  }
}

// ---------- 设计时配置 ----------
const devVisible = ref(false)
async function openDevelopConfig(n: Record<string, any>) {
  try {
    const res: any = await nodeDetail(n.id)
    activeNode.value = res.data || n
  } catch {
    activeNode.value = n
  }
  devVisible.value = true
}

// ---------- 使用人数(在线会话按节点聚合) ----------
const onlineVisible = ref(false)
const onlineLoading = ref(false)
const onlineRows = ref<Record<string, any>[]>([])
const onlineCount = computed(() =>
  onlineRows.value.filter((r) => String(r.nodeId) === String(activeNode.value?.id)).length
)
const onlineTotal = computed(() => onlineRows.value.length)
const onlineUnbound = computed(() => onlineRows.value.filter((r) => r.nodeId == null).length)

async function onRuntimeSplit(command: string, n: Record<string, any>) {
  if (command !== 'online') return
  activeNode.value = n
  onlineVisible.value = true
  onlineLoading.value = true
  onlineRows.value = []
  try {
    const res: any = await onlineList()
    onlineRows.value = res.data || []
  } catch {
    ElMessage.error('获取在线用户失败（可能缺少 system:online:list 权限）')
  } finally {
    onlineLoading.value = false
  }
}
function formatTime(t: any) {
  if (t === null || t === undefined || t === '') return '—'
  try {
    // 后端全局 Long→String, 毫秒时间戳可能是 "1797..." 纯数字字符串; 需先转 Number 再构造 Date
    const raw = String(t)
    const d = /^\d{10,13}$/.test(raw) ? new Date(Number(raw)) : new Date(t)
    return isNaN(d.getTime()) ? raw : d.toLocaleString('zh-CN', { hour12: false })
  } catch {
    return String(t)
  }
}

// ---------- 退出(对齐旧 index.ftl confirm 后清 cookie 跳 logout) ----------
async function onUserCommand(command: string) {
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
        confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning'
      })
    } catch {
      return
    }
    await userStore.logout()
    router.push('/login')
  }
}

onMounted(async () => {
  loading.value = true
  try {
    if (!userStore.userInfo) {
      try { await userStore.fetchUserInfo() } catch { /* 401 由守卫处理 */ }
    }
    await nodeStore.init()
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.node-entry {
  position: relative;
  min-height: 100vh;
  background: linear-gradient(135deg, #0b1f3a 0%, #123a6b 48%, #0e7490 100%);
  overflow: hidden;
}
.entry-bg {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 12% 12%, rgba(56, 189, 248, 0.28), transparent 42%),
    radial-gradient(circle at 88% 80%, rgba(99, 102, 241, 0.24), transparent 46%);
  pointer-events: none;
}
.entry-header {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 34px;
}
.brand { display: flex; align-items: center; gap: 12px; color: #fff; }
.brand-mark {
  width: 40px; height: 40px; border-radius: 12px;
  background: linear-gradient(135deg, #38bdf8, #6366f1);
  display: flex; align-items: center; justify-content: center;
  font-size: 22px; font-weight: 800; box-shadow: 0 8px 24px rgba(56, 189, 248, 0.35);
}
.brand-name { font-size: 17px; font-weight: 800; letter-spacing: 0.5px; }
.brand-sub { font-size: 12px; color: rgba(226, 241, 255, 0.72); margin-top: 2px; }
.header-right { display: flex; align-items: center; gap: 14px; }
.user-chip { display: flex; align-items: center; gap: 8px; color: #eaf4ff; cursor: pointer; outline: none; }
.user-name { font-size: 13.5px; }

.entry-main { position: relative; z-index: 2; max-width: 1240px; margin: 0 auto; padding: 10px 34px 60px; }

.toolbar-card {
  display: flex; align-items: center; justify-content: space-between; gap: 16px;
  background: rgba(255, 255, 255, 0.97); border-radius: 14px;
  padding: 14px 18px; margin-bottom: 20px;
  box-shadow: 0 10px 30px rgba(4, 20, 44, 0.22);
}
.toolbar-left { display: flex; align-items: center; gap: 12px; flex: 1; }
.search-input { max-width: 460px; }
.result-count { font-size: 13px; color: #64748b; white-space: nowrap; }

.node-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(330px, 1fr)); gap: 18px; }
.node-card {
  background: rgba(255, 255, 255, 0.97); border-radius: 16px; padding: 16px 18px 14px;
  box-shadow: 0 14px 38px rgba(4, 20, 44, 0.28); border: 1px solid rgba(255, 255, 255, 0.6);
  cursor: pointer; transition: transform 0.16s ease, box-shadow 0.16s ease;
  display: flex; flex-direction: column;
}
.node-card:hover { transform: translateY(-4px); box-shadow: 0 20px 46px rgba(4, 20, 44, 0.38); }

.card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; }
.card-title {
  font-size: 16px; font-weight: 800; color: #0f2748; line-height: 1.4;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.title-prefix { color: #2f6fb8; font-weight: 700; }
.card-domain { font-size: 12.5px; color: #64748b; margin: 8px 0 14px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

.card-primary { display: flex; gap: 8px; margin-bottom: 10px; }
.card-primary .btn-design { flex: 1; color: #2f6fb8; border-color: #b9d6f5; }
.card-primary .btn-runtime { flex: 1; }
.btn-split { padding-left: 10px; padding-right: 10px; }

.card-manage {
  display: flex; flex-wrap: wrap; align-items: center; gap: 2px 10px;
  border-top: 1px dashed #e2e8f0; padding-top: 8px; margin-top: auto;
}
.card-manage .el-button { margin-left: 0; }

.node-empty { grid-column: 1 / -1; background: rgba(255, 255, 255, 0.94); border-radius: 16px; padding: 30px 0; }

.online-summary { text-align: center; padding: 6px 0 14px; }
.online-num { font-size: 34px; font-weight: 800; color: #2563eb; line-height: 1.1; }
.online-label { font-size: 12.5px; color: #64748b; margin-top: 4px; }
.online-note { margin-top: 12px; font-size: 12px; color: #94a3b8; line-height: 1.7; }
</style>
