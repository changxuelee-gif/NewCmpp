<template>
  <!-- 运行时门户-搜索(业务人员): 阶段9b-5a 起双模式
       1) 索引检索: 走 /search/runtime 通用索引(节点×表单/内容), 对齐旧 SearchPlugin.getData;
       2) 内容库检索: 走 /portal/runtime/search 标题/摘要/正文 LIKE(9b-6b-2b 保留)。
       节点授权由后端 DataScopeHelper 兜底, 越权返回 10003。开发者 licx 2026-12 -->
  <div class="rt-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><Search /></el-icon>
          <span>运行时搜索</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">节点 × 表单 / 内容通用索引</el-tag>
        </div>
        <el-radio-group v-model="mode" @change="onModeChange">
          <el-radio-button value="index">索引检索</el-radio-button>
          <el-radio-button value="content">内容库检索</el-radio-button>
        </el-radio-group>
      </div>

      <!-- ============ 模式一: 通用索引检索(/search/runtime) ============ -->
      <template v-if="mode === 'index'">
        <div class="rt-search">
          <el-select v-model="bizType" style="width: 150px" @change="onIndexSearch">
            <el-option label="全部业务域" value="" />
            <el-option label="内容索引" value="CONTENT" />
            <el-option label="表单索引" value="FORM" />
          </el-select>
          <el-input v-model="kw" placeholder="关键词：空格=AND，#=OR，前缀 - =NOT" clearable style="width: 360px"
            @keyup.enter="onIndexSearch" @clear="onIndexSearch">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :icon="Search" @click="onIndexSearch">搜索</el-button>
          <span class="rt-hint">本地索引引擎即时检索；高精度分词/打分待阶段10 Solr</span>
        </div>

        <el-table :data="hits" v-loading="loading" border stripe class="rt-table" @row-click="openHit">
          <el-table-column prop="title" label="标题" min-width="240" show-overflow-tooltip>
            <template #default="{ row }"><span class="link-title">{{ row.title || '(无标题)' }}</span></template>
          </el-table-column>
          <el-table-column prop="bizId" label="业务ID" width="190" show-overflow-tooltip />
          <el-table-column prop="contentText" label="内容摘要" min-width="280" show-overflow-tooltip />
          <el-table-column label="相关度" width="90" align="center">
            <template #default="{ row }">{{ row.score ?? '—' }}</template>
          </el-table-column>
          <template #empty>
            <el-empty description="未命中，或当前节点尚未建立搜索索引（请联系管理员在设计时「搜索索引」中创建并重建）" />
          </template>
        </el-table>

        <div class="rt-pager">
          <el-pagination
            v-model:current-page="pageNum" v-model:page-size="pageSize" :total="total"
            :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next, jumper"
            background @size-change="loadHits" @current-change="loadHits"
          />
        </div>
      </template>

      <!-- ============ 模式二: 内容库检索(/portal/runtime/search) ============ -->
      <template v-else>
        <div class="rt-search">
          <el-input v-model="keyword" placeholder="输入关键词搜索标题 / 摘要 / 正文" clearable style="width: 320px"
            @keyup.enter="onContentSearch" @clear="onContentSearch">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :icon="Search" @click="onContentSearch">搜索</el-button>
        </div>

        <el-table :data="rows" v-loading="loading" border stripe class="rt-table" @row-click="openDetail">
          <el-table-column prop="title" label="标题" min-width="240" show-overflow-tooltip>
            <template #default="{ row }"><span class="link-title">{{ row.title }}</span></template>
          </el-table-column>
          <el-table-column prop="summary" label="摘要" min-width="260" show-overflow-tooltip />
          <el-table-column prop="author" label="作者" width="100" show-overflow-tooltip />
          <el-table-column prop="viewCount" label="浏览" width="90" align="center" />
          <el-table-column prop="publishTime" label="发布时间" width="160" />
          <template #empty><el-empty description="未搜索到相关内容" /></template>
        </el-table>

        <div class="rt-pager">
          <el-pagination
            v-model:current-page="cpage" v-model:page-size="csize" :total="ctotal"
            :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next, jumper"
            background @size-change="loadContent" @current-change="loadContent"
          />
        </div>
      </template>
    </el-card>

    <!-- 索引命中详情抽屉 -->
    <el-drawer v-model="hitVisible" title="索引命中详情" size="580px">
      <div class="detail-meta">
        <el-tag size="small" type="success" effect="plain">通用索引命中</el-tag>
        <span>业务ID：{{ currentHit?.bizId }}</span>
        <span v-if="currentHit?.score != null">相关度：{{ currentHit.score }}</span>
      </div>
      <div class="detail-content">{{ currentHit?.contentText || '（无摘要文本）' }}</div>
      <el-descriptions v-if="currentHit?.fields && Object.keys(currentHit.fields).length"
        :column="1" border size="small" class="hit-fields" title="字段快照">
        <el-descriptions-item v-for="(v, k) in currentHit.fields" :key="String(k)" :label="String(k)">
          {{ formatField(v) }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>

    <!-- 内容详情抽屉(旧内容库模式) -->
    <el-drawer v-model="detailVisible" :title="current?.title || '内容详情'" size="560px">
      <div class="detail-meta">
        <el-tag size="small" type="info">{{ current?.source || 'CMPP' }}</el-tag>
        <span>作者：{{ current?.author || '—' }}</span>
        <span>浏览：{{ current?.viewCount || 0 }}</span>
        <span v-if="current?.publishTime">发布：{{ current.publishTime }}</span>
      </div>
      <div class="detail-content" v-html="current?.contentHtml || current?.summary || '暂无正文内容'"></div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { rtSearch } from '@/api/portalRuntime'
import { searchRuntime } from '@/api/search'

type Mode = 'index' | 'content'
const mode = ref<Mode>('index')

// ---- 模式一: 通用索引检索 ----
const loading = ref(false)
const hits = ref<any[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const kw = ref('')
const bizType = ref('CONTENT')
const hitVisible = ref(false)
const currentHit = ref<any>(null)

async function loadHits() {
  loading.value = true
  try {
    const res = await searchRuntime({
      bizType: bizType.value || undefined,
      keyword: kw.value || undefined,
      pageNum: pageNum.value,
      pageSize: pageSize.value
    })
    hits.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
function onIndexSearch() {
  pageNum.value = 1
  loadHits()
}
function openHit(row: any) {
  currentHit.value = row
  hitVisible.value = true
}
function formatField(v: any) {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'object') return JSON.stringify(v)
  return String(v)
}

// ---- 模式二: 内容库检索(9b-6b-2b 保留) ----
const rows = ref<any[]>([])
const ctotal = ref(0)
const cpage = ref(1)
const csize = ref(10)
const keyword = ref('')
const detailVisible = ref(false)
const current = ref<any>(null)

async function loadContent() {
  loading.value = true
  try {
    const res = await rtSearch({
      pageNum: cpage.value,
      pageSize: csize.value,
      keyword: keyword.value || undefined
    })
    rows.value = res.data?.records || []
    ctotal.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
function onContentSearch() {
  cpage.value = 1
  loadContent()
}
function openDetail(row: any) {
  current.value = row
  detailVisible.value = true
}

function onModeChange() {
  if (mode.value === 'index') loadHits()
  else loadContent()
}

onMounted(loadHits)
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 14px; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.rt-search { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 14px; }
.rt-hint { font-size: 12px; color: #94a3b8; }
.rt-table { width: 100%; cursor: pointer; }
.link-title { color: #2f7bff; font-weight: 600; }
.rt-pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.detail-meta { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; font-size: 12.5px; color: #64748b; margin-bottom: 16px; }
.detail-content { font-size: 14px; line-height: 1.9; color: #1e293b; word-break: break-word; }
.detail-content :deep(img) { max-width: 100%; border-radius: 8px; }
.hit-fields { margin-top: 18px; }
</style>
