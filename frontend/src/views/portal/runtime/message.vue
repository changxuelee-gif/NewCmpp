<template>
  <!-- 运行时门户-站内消息/公告(业务人员只读): 对齐旧 runtime/message (licx 2026-12 阶段9b-6b-2b) -->
  <div class="rt-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><ChatDotRound /></el-icon>
          <span>站内消息</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">当前节点有效公告</el-tag>
        </div>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
      </div>

      <div v-loading="loading" class="msg-list">
        <el-empty v-if="!loading && !messages.length" description="暂无有效消息" />
        <el-card v-for="m in messages" :key="m.id" shadow="hover" class="msg-item">
          <div class="msg-head">
            <div class="msg-title">
              <el-icon class="msg-icon"><BellFilled /></el-icon>
              <span>{{ m.title }}</span>
            </div>
            <div class="msg-meta">
              <el-tag v-if="m.nodeName" size="small" type="warning" effect="plain">{{ m.nodeName }}</el-tag>
              <span class="msg-creator">{{ m.creator || '系统' }}</span>
              <span class="msg-time">{{ m.createTime }}</span>
            </div>
          </div>
          <div class="msg-content" v-html="m.content || ''"></div>
          <div v-if="m.expireTime" class="msg-expire">有效期至 {{ m.expireTime }}</div>
        </el-card>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ChatDotRound, Refresh, BellFilled } from '@element-plus/icons-vue'
import { rtMessages } from '@/api/portalRuntime'

// 运行时消息: 登录即可, 后端按当前节点 + 全局公告 + 未过期过滤
const loading = ref(false)
const messages = ref<any[]>([])

async function load() {
  loading.value = true
  try {
    const res = await rtMessages({ limit: 50 })
    messages.value = res.data || []
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.msg-list { display: flex; flex-direction: column; gap: 12px; }
.msg-item { border-radius: 12px; }
.msg-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.msg-title { display: flex; align-items: center; gap: 8px; font-size: 15px; font-weight: 700; color: #0f2748; }
.msg-icon { color: #2f7bff; }
.msg-meta { display: flex; align-items: center; gap: 10px; font-size: 12px; color: #94a3b8; }
.msg-content { margin-top: 10px; font-size: 13.5px; line-height: 1.7; color: #334155; word-break: break-word; }
.msg-content :deep(p) { margin: 4px 0; }
.msg-expire { margin-top: 10px; font-size: 12px; color: #f59e0b; }
</style>
