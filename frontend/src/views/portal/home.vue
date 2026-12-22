<template>
  <!-- 运行时门户-运行工作台(欢迎页): 对齐旧 /runtime 主框架首页, 菜单来自节点 menuJson (licx 2026-12 阶段9b-6) -->
  <div class="portal-home" v-loading="loading">
    <el-card class="welcome-card" shadow="never">
      <div class="welcome-left">
        <div class="welcome-hi">{{ greeting }}，{{ userStore.userInfo?.cnName || userStore.userInfo?.username || '业务用户' }}</div>
        <div class="welcome-sub">
          当前运行节点：<b>{{ nodeStore.currentNode?.nodeName || '未选择' }}</b>
          （{{ nodeStore.currentNode?.nodeCode || '—' }}）
          <el-tag
            v-if="nodeStore.currentNode?.env"
            size="small"
            :type="nodeStore.currentNode.env === 'prod' ? 'danger' : 'info'"
            effect="dark"
            style="margin-left: 8px"
          >{{ nodeStore.currentNode.env }}</el-tag>
          <span v-if="nodeStore.currentNode?.domain" class="welcome-domain"> · {{ nodeStore.currentNode.domain }}</span>
        </div>
        <div class="welcome-tip">
          运行时门户面向业务操作人员；节点运行时菜单、欢迎页与头尾注入由设计时「系统管理 → 节点环境 → 门户配置」按节点维护。
        </div>
      </div>
      <div class="welcome-right">
        <el-button v-if="canDesign" type="primary" size="large" @click="goDesign">
          <el-icon><Grid /></el-icon>进入设计时
        </el-button>
      </div>
    </el-card>

    <!-- 外链欢迎页: iframe 嵌入 -->
    <el-card v-if="welcomeExternal" class="iframe-card" shadow="never" body-style="padding:0">
      <iframe :src="welcomeUrl" class="welcome-iframe" title="节点欢迎页"></iframe>
    </el-card>
    <!-- 内部欢迎页: 按钮跳转(避免 SPA 嵌套 iframe) -->
    <el-card v-else-if="welcomeInternal" class="welcome-card" shadow="never">
      <el-button type="primary" @click="router.push(welcomeUrl)">
        打开节点欢迎页：{{ welcomeUrl }}
      </el-button>
    </el-card>

    <!-- 节点配置菜单卡片网格(来自 node_portal_config.menuJson); 未配置时给空态引导, 不塞系统固定项冒充节点菜单 -->
    <div v-if="menus.length" class="menu-grid">
      <el-card
        v-for="(m, idx) in menus"
        :key="m.key || menuTarget(m) || idx"
        class="menu-card"
        shadow="hover"
        @click="openMenu(m)"
      >
        <div class="menu-icon"><el-icon><component :is="m.icon || 'Menu'" /></el-icon></div>
        <div class="menu-title">{{ menuTitle(m) }}</div>
        <div class="menu-path">{{ menuTarget(m) }}</div>
      </el-card>
    </div>
    <el-card v-else class="menu-empty-card" shadow="never">
      <el-empty description="该节点尚未配置运行时菜单">
        <template #image>
          <el-icon :size="46" color="#94a3b8"><Menu /></el-icon>
        </template>
        <div class="empty-tip">
          运行时左侧菜单由该节点的门户配置（menuJson）驱动；可在「节点列表 → 运行时配置」中插入模板并维护。<br />
          工作台、待办、消息、搜索等系统固定功能可直接使用左侧底部「系统功能」区。
        </div>
        <el-button v-if="canDesign" type="primary" plain size="small" @click="goNodeEntry">
          <el-icon><Grid /></el-icon>前往节点列表配置
        </el-button>
      </el-empty>
    </el-card>

    <!-- 阶段10e: 节点更新日志(对齐旧 runtime changelog_runtime.ftl, 数据来自 node_portal_config.changelog_json) -->
    <el-card v-if="changelogGroups.length" class="changelog-card" shadow="never">
      <template #header>
        <span class="cl-title"><el-icon><Document /></el-icon> 更新日志</span>
      </template>
      <el-timeline>
        <el-timeline-item
          v-for="(g, i) in changelogGroups"
          :key="i"
          :timestamp="g.date"
          placement="top"
          type="primary"
        >
          <div v-for="(t, j) in g.items" :key="j" class="cl-item">· {{ t }}</div>
        </el-timeline-item>
      </el-timeline>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Menu } from '@element-plus/icons-vue'
import { useNodeStore } from '@/stores/node'
import { useUserStore } from '@/stores/user'
import {
  getPortalConfigApi,
  normalizePortalMenuJson,
  flattenPortalMenus,
  menuTitle,
  menuTarget,
  type NodePortalConfig,
  type PortalMenu
} from '@/api/portal'
import { openPortalMenu } from '@/utils/portal'

const router = useRouter()
const nodeStore = useNodeStore()
const userStore = useUserStore()

const loading = ref(false)
const config = ref<NodePortalConfig | null>(null)
const menus = ref<PortalMenu[]>([])

const welcomeUrl = computed(() => config.value?.welcomeUrl || '')
const welcomeExternal = computed(() => /^https?:\/\//i.test(welcomeUrl.value))
const welcomeInternal = computed(() => welcomeUrl.value.startsWith('/'))

// 阶段10e: 解析旧 changelogInject 嵌套结构 {"changelog":[{changeDate,changeDetail:[{title}]}]}
const changelogGroups = computed(() => {
  try {
    const obj = JSON.parse(config.value?.changelogJson || '{}')
    const arr = Array.isArray(obj?.changelog) ? obj.changelog : []
    return arr
      .map((g: any) => ({
        date: g.changeDate || '',
        items: Array.isArray(g.changeDetail)
          ? g.changeDetail.map((d: any) => d.title).filter(Boolean)
          : []
      }))
      .filter((g: any) => g.date || g.items.length)
  } catch {
    return []
  }
})

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '凌晨好'
  if (h < 12) return '上午好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

async function load() {
  loading.value = true
  try {
    const res = await getPortalConfigApi(nodeStore.currentNodeId || '0')
    config.value = res.data
    // 阶段15: 兼容老系统 topBar+accordion 递归结构与旧扁平数组, 工作台卡片统一展平为叶子菜单
    const norm = normalizePortalMenuJson(res.data?.menuJson)
    menus.value = flattenPortalMenus(norm)
  } finally {
    loading.value = false
  }
}

function openMenu(m: PortalMenu) {
  openPortalMenu(router, m, nodeStore.currentNodeId)
}
function goDesign() {
  router.push({ path: '/dashboard', query: { nodeId: nodeStore.currentNodeId } })
}
function goNodeEntry() {
  router.push('/nodes')
}
// 仅具备设计时工作台权限的用户显示「进入设计时/前往配置」(与 PortalLayout canDesign 口径一致)
const canDesign = computed(() => {
  const p = userStore.permissions || []
  return p.includes('*') || p.includes('dashboard:view')
})

onMounted(load)
watch(() => nodeStore.currentNodeId, load)
</script>

<style scoped>
.portal-home {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.welcome-card {
  border-radius: 16px;
  border: 1px solid rgba(148, 197, 255, 0.25);
  background: rgba(255, 255, 255, 0.92);
}
.welcome-card :deep(.el-card__body) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.welcome-hi {
  font-size: 22px;
  font-weight: 800;
  color: #0f2748;
}
.welcome-sub {
  margin-top: 10px;
  font-size: 14px;
  color: #334155;
}
.welcome-domain {
  color: #64748b;
  font-size: 13px;
}
.welcome-tip {
  margin-top: 10px;
  font-size: 12.5px;
  color: #64748b;
}
.iframe-card {
  border-radius: 16px;
  overflow: hidden;
}
.welcome-iframe {
  width: 100%;
  height: 62vh;
  border: 0;
  display: block;
}
.menu-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 16px;
}
.menu-card {
  border-radius: 14px;
  cursor: pointer;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
  background: rgba(255, 255, 255, 0.94);
}
.menu-card:hover {
  transform: translateY(-3px);
}
.menu-empty-card {
  border-radius: 16px;
  border: 1px dashed rgba(148, 197, 255, 0.4);
  background: rgba(255, 255, 255, 0.94);
}
.menu-empty-card :deep(.el-empty__description) {
  margin-top: 8px;
}
.empty-tip {
  font-size: 13px;
  line-height: 1.9;
  color: #64748b;
  max-width: 620px;
  margin: 0 auto 14px;
}
.menu-icon {
  width: 46px;
  height: 46px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  color: #fff;
  background: linear-gradient(135deg, #38bdf8, #6366f1);
  margin-bottom: 12px;
}
.menu-title {
  font-size: 15.5px;
  font-weight: 700;
  color: #0f2748;
}
.menu-path {
  margin-top: 6px;
  font-size: 12px;
  color: #94a3b8;
  word-break: break-all;
}
.changelog-card {
  border-radius: 16px;
  border: 1px solid rgba(148, 197, 255, 0.25);
  background: rgba(255, 255, 255, 0.94);
}
.cl-title {
  font-weight: 700;
  color: #0f2748;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.cl-item {
  font-size: 13.5px;
  color: #334155;
  line-height: 1.9;
}
</style>
