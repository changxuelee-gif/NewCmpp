<template>
  <!-- 运行时门户-动态发布内容(业务人员): 节点内容列表 + 详情, 对齐旧 runtime/xlist 动态列表操作链 (licx 2026-12 阶段9b-6b-2b) -->
  <div class="rt-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><Files /></el-icon>
          <span>发布页面 / 动态内容</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">节点已发布内容</el-tag>
        </div>
        <div class="rt-search">
          <el-select v-model="status" style="width: 130px" @change="onSearch">
            <el-option label="已发布" :value="2" />
            <el-option label="全部状态" :value="''" />
            <el-option label="草稿" :value="0" />
            <el-option label="待审核" :value="1" />
            <el-option label="已下线" :value="3" />
          </el-select>
          <el-input v-model="keyword" placeholder="标题关键字" clearable style="width: 220px"
            @keyup.enter="onSearch" @clear="onSearch">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
        </div>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe class="rt-table" @row-click="openDetail">
        <el-table-column prop="title" label="标题" min-width="240" show-overflow-tooltip>
          <template #default="{ row }"><span class="link-title">{{ row.title }}</span></template>
        </el-table-column>
        <el-table-column prop="author" label="作者" width="100" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="120" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTag(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="viewCount" label="浏览" width="90" align="center" />
        <el-table-column prop="publishTime" label="发布时间" width="160" />
        <template #empty><el-empty description="暂无内容" /></template>
      </el-table>

      <div class="rt-pager">
        <el-pagination
          v-model:current-page="pageNum" v-model:page-size="pageSize" :total="total"
          :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next, jumper"
          background @size-change="load" @current-change="load"
        />
      </div>
    </el-card>

    <el-drawer v-model="detailVisible" :title="current?.title || '内容详情'" size="560px">
      <div class="detail-meta">
        <el-tag size="small" :type="statusTag(current?.status)">{{ statusText(current?.status) }}</el-tag>
        <span>作者：{{ current?.author || '—' }}</span>
        <span>来源：{{ current?.source || '—' }}</span>
        <span>浏览：{{ current?.viewCount || 0 }}</span>
        <span v-if="current?.publishTime">发布：{{ current.publishTime }}</span>
      </div>
      <div class="detail-summary" v-if="current?.summary">{{ current.summary }}</div>
      <div class="detail-content" v-html="current?.contentHtml || '暂无正文内容'"></div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Search, Files } from '@element-plus/icons-vue'
import { rtContentsPage } from '@/api/portalRuntime'

const loading = ref(false)
const rows = ref<any[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const keyword = ref('')
const status = ref<number | ''>(2)
const detailVisible = ref(false)
const current = ref<any>(null)

function statusText(s: number) {
  return { 0: '草稿', 1: '待审核', 2: '已发布', 3: '已下线' }[s] || '未知'
}
function statusTag(s: number) {
  return ({ 0: 'info', 1: 'warning', 2: 'success', 3: 'danger' } as Record<number, string>)[s] || 'info'
}

async function load() {
  loading.value = true
  try {
    const res = await rtContentsPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      status: status.value === '' ? undefined : status.value
    })
    rows.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
function onSearch() {
  pageNum.value = 1
  load()
}
function openDetail(row: any) {
  current.value = row
  detailVisible.value = true
}

onMounted(load)
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 14px; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.rt-search { display: flex; align-items: center; gap: 8px; }
.rt-table { width: 100%; cursor: pointer; }
.link-title { color: #2f7bff; font-weight: 600; }
.rt-pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.detail-meta { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; font-size: 12.5px; color: #64748b; margin-bottom: 14px; }
.detail-summary { background: #f1f5f9; border-radius: 8px; padding: 10px 14px; font-size: 13px; color: #475569; line-height: 1.7; margin-bottom: 14px; }
.detail-content { font-size: 14px; line-height: 1.9; color: #1e293b; word-break: break-word; }
.detail-content :deep(img) { max-width: 100%; border-radius: 8px; }
</style>
