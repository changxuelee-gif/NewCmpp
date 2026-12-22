<template>
  <!-- 运行时门户自定义页面 iframe 容器(阶段15 对齐旧 runtime centerTabPanel.addIframe) -->
  <div class="rt-frame">
    <div class="frame-toolbar">
      <el-button size="small" @click="goBack">
        <el-icon><Back /></el-icon><span>返回</span>
      </el-button>
      <span class="frame-title" :title="title">{{ title }}</span>
      <div class="frame-actions">
        <el-button size="small" @click="reload">
          <el-icon><Refresh /></el-icon><span>刷新</span>
        </el-button>
        <el-button size="small" type="primary" plain @click="openExternal">
          <el-icon><TopRight /></el-icon><span>新窗口打开</span>
        </el-button>
      </div>
    </div>
    <div class="frame-body">
      <iframe
        v-if="safeUrl"
        :key="frameKey"
        :src="safeUrl"
        class="frame-iframe"
        :title="title"
        referrerpolicy="no-referrer-when-downgrade"
      ></iframe>
      <el-empty v-else description="无效或缺失的页面地址" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

// 运行时菜单 url 指向的自定义页面(旧 jhtml/html/同源发布页)在门户内容区内嵌打开。
// 开发者 licx 2026-12 阶段15。外链默认新标签(见 utils/portal.ts), 仅显式 embed 或同源页面进入本容器。
const route = useRoute()
const router = useRouter()

const rawUrl = computed(() => {
  const u = String(route.query.url || '')
  try {
    return decodeURIComponent(u)
  } catch {
    return u
  }
})
const title = computed(() => String(route.query.title || '自定义页面'))
// 仅允许 http(s) 或站内相对路径, 拒绝 javascript: 等危险协议
const safeUrl = computed(() => {
  const u = rawUrl.value
  if (/^https?:\/\//i.test(u)) return u
  if (u.startsWith('/')) return u
  return ''
})
const frameKey = ref(0)
function reload() {
  frameKey.value++
}
function openExternal() {
  if (safeUrl.value) window.open(safeUrl.value, '_blank', 'noopener')
}
function goBack() {
  router.back()
}
</script>

<style scoped>
.rt-frame {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 118px);
  min-height: 420px;
  background: #fff;
  border-radius: 14px;
  overflow: hidden;
  border: 1px solid rgba(15, 42, 80, 0.08);
}
.frame-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 14px;
  border-bottom: 1px solid #eef2f7;
  background: #f8fafc;
}
.frame-title {
  flex: 1;
  font-size: 13.5px;
  font-weight: 600;
  color: #1e293b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.frame-actions {
  display: flex;
  gap: 8px;
}
.frame-body {
  flex: 1;
  position: relative;
  background: #fff;
}
.frame-iframe {
  width: 100%;
  height: 100%;
  border: 0;
  display: block;
}
</style>
