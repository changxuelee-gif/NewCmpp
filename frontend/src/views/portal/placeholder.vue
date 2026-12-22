<template>
  <!-- 运行时门户通用菜单占位页: 未迁入的运行时业务子页不白屏、不死链 (licx 2026-12 阶段9b-6) -->
  <div class="portal-placeholder">
    <el-card shadow="never" class="ph-card">
      <el-result icon="info" :title="title" sub-title="该运行时业务页面属于节点运行时门户，将在运行时业务迁移阶段（9b-6b / 阶段10）接入；当前可先在设计时使用对应模块完成操作。">
        <template #extra>
          <el-button type="primary" @click="goHome">返回运行工作台</el-button>
          <el-button v-if="designPath" @click="router.push(designPath)">在设计时打开对应模块</el-button>
        </template>
      </el-result>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useNodeStore } from '@/stores/node'
import {
  getPortalConfigApi,
  normalizePortalMenuJson,
  flattenPortalMenus,
  menuTarget,
  type PortalMenu
} from '@/api/portal'

const route = useRoute()
const router = useRouter()
const nodeStore = useNodeStore()

const menus = ref<PortalMenu[]>([])

// 门户 path 段 -> 现阶段可复用的设计时模块路由
const DESIGN_MAP: Record<string, string> = {
  form: '/form',
  todo: '/workflow/todo',
  message: '/platform/message',
  search: '/resource',
  page: '/publish/page',
  workbench: '/dashboard'
}

const seg = computed(() => {
  const parts = route.path.split('/').filter(Boolean)
  return parts[parts.length - 1] || ''
})
const title = computed(() => {
  const hit = menus.value.find((m) => menuTarget(m).endsWith('/' + seg.value))
  return hit?.title || hit?.text || `运行时模块 · ${seg.value || '未知'}`
})
const designPath = computed(() => DESIGN_MAP[seg.value] || '')

async function load() {
  try {
    const res = await getPortalConfigApi(nodeStore.currentNodeId || '0')
    // 阶段15: 兼容老系统 topBar+accordion 与旧扁平数组, 统一展平为叶子菜单
    menus.value = flattenPortalMenus(normalizePortalMenuJson(res.data?.menuJson))
  } catch {
    menus.value = []
  }
}

function goHome() {
  router.push({ path: '/runtime/home', query: { nodeId: nodeStore.currentNodeId } })
}

onMounted(load)
watch(() => nodeStore.currentNodeId, load)
</script>

<style scoped>
.portal-placeholder {
  display: flex;
  justify-content: center;
  padding: 24px 0;
}
.ph-card {
  width: 100%;
  max-width: 820px;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.94);
}
</style>
