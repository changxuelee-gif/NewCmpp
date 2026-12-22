<template>
  <div class="page-card">
    <div class="toolbar">
      <el-alert type="info" :closable="false" show-icon style="flex:1;max-width:560px"
        title="在线用户基于 Sa-Token 内存会话(单实例); 接入 sa-token-redis 后支持集群在线列表。强踢后该 Token 立即失效。" />
      <div class="spacer" />
      <el-button :icon="Refresh" @click="loadData">刷新</el-button>
      <el-switch v-model="autoRefresh" active-text="10s 自动刷新" @change="toggleAuto" />
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="username" label="登录账号" width="150" />
      <el-table-column prop="cnName" label="姓名" width="140">
        <template #default="{ row }">{{ row.cnName || '-' }}</template>
      </el-table-column>
      <el-table-column prop="tokenMasked" label="会话 Token" min-width="200">
        <template #default="{ row }">
          <code class="perm-code">{{ row.tokenMasked }}</code>
          <el-tag v-if="row.current" type="success" size="small" effect="dark" style="margin-left:8px">当前会话</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="userId" label="用户ID" width="180" show-overflow-tooltip />
      <el-table-column prop="loginTime" label="登录时间" width="180">
        <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" align="center">
        <template #default="{ row }">
          <el-button v-if="!row.current" link type="danger" @click="onKick(row)">强踢下线</el-button>
          <span v-else class="muted">不可踢自己</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { onlineList, onlineKickout } from '@/api/system'

// 在线用户 (licx 2026-12 阶段4)
const loading = ref(false)
const list = ref<any[]>([])
const autoRefresh = ref(false)
let timer: ReturnType<typeof setInterval> | null = null

const formatTime = (ts: any) => {
  if (!ts) return '-'
  // 后端 TokenSession.createTime 为毫秒时间戳(数字)
  const n = Number(ts)
  if (!Number.isNaN(n) && n > 0) {
    const d = new Date(n)
    const p = (x: number) => String(x).padStart(2, '0')
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
  }
  return String(ts)
}

const loadData = async () => {
  loading.value = true
  try {
    const res = await onlineList()
    list.value = res.data || []
  } finally {
    loading.value = false
  }
}

const toggleAuto = (on: boolean) => {
  if (timer) { clearInterval(timer); timer = null }
  if (on) timer = setInterval(loadData, 10000)
}

const onKick = async (row: any) => {
  await ElMessageBox.confirm(`确认强踢用户「${row.username}」下线？该会话将立即失效。`, '强踢确认', { type: 'warning' })
  await onlineKickout(row.tokenValue)
  ElMessage.success('已强踢下线')
  loadData()
}

onMounted(loadData)
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>

<style scoped>
.perm-code {
  background: #f1f5f9;
  color: #0f766e;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 12px;
}
.muted { color: #94a3b8; font-size: 12px; }
</style>
