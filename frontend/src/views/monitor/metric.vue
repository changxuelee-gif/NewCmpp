<template>
  <div class="metric-page">
    <!-- 筛选栏 -->
    <el-card shadow="never" class="filter-card">
      <div class="toolbar">
        <el-select v-model="query.metricName" placeholder="选择指标" clearable filterable style="width: 260px" @change="loadTrend">
          <el-option v-for="n in names" :key="n" :label="n" :value="n" />
        </el-select>
        <el-select v-model="query.limit" style="width: 150px" @change="loadTrend">
          <el-option :value="50" label="最近 50 点" />
          <el-option :value="100" label="最近 100 点" />
          <el-option :value="300" label="最近 300 点" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadTrend">查询趋势</el-button>
        <el-button :icon="Refresh" @click="loadNamesAndPage">刷新</el-button>
        <span class="tip">数据来源：旧 cmpp_monitor_log 迁移（13721 条）与运行时采样</span>
      </div>
    </el-card>

    <!-- 趋势图 -->
    <el-card shadow="never" class="chart-card">
      <template #header>
        <span class="card-title">指标趋势{{ query.metricName ? ' · ' + query.metricName : '（全部指标最近采样）' }}</span>
      </template>
      <div v-if="trend.length" class="chart-wrap">
        <svg :viewBox="`0 0 ${W} ${H}`" class="trend-svg" preserveAspectRatio="none">
          <polyline :points="linePoints" fill="none" stroke="#2f7bff" stroke-width="2" />
          <circle v-for="(p, i) in trendPoints" :key="i" :cx="p.x" :cy="p.y" r="3.2" fill="#2f7bff">
            <title>{{ p.label }} ＝ {{ p.value }}</title>
          </circle>
        </svg>
        <div class="chart-meta">
          <span>最小 <b>{{ minV }}</b></span>
          <span>最大 <b>{{ maxV }}</b></span>
          <span>平均 <b>{{ avgV }}</b></span>
          <span>样本 <b>{{ trend.length }}</b></span>
        </div>
      </div>
      <el-empty v-else description="暂无趋势数据，请先运行 migration/schedule 迁移器导入 cmpp_monitor_log" />
    </el-card>

    <!-- 明细表 -->
    <el-card shadow="never" class="table-card">
      <template #header><span class="card-title">监控明细</span></template>
      <el-table :data="rows" v-loading="loading" stripe size="default">
        <el-table-column prop="issueDate" label="采样时间" width="180" />
        <el-table-column prop="metricName" label="指标名" min-width="220" show-overflow-tooltip />
        <el-table-column prop="metricValue" label="数值" width="140" align="right">
          <template #default="{ row }"><span class="num">{{ row.metricValue }}</span></template>
        </el-table-column>
        <el-table-column prop="details" label="详情" min-width="260" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.source === 'legacy' ? 'info' : 'success'">{{ row.source }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="legacyId" label="旧ID" width="100" />
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, prev, pager, next" :total="total"
                       :page-size="query.pageSize" :current-page="query.pageNum" @current-change="onPage" />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
// 阶段9a 监控指标时序页  开发者: licx 2026-12
import { computed, onMounted, reactive, ref } from 'vue'
import { Search, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { metricNames, metricPage, metricTrend } from '@/api/schedule'

const W = 900
const H = 260
const PAD = 38

const names = ref<string[]>([])
const rows = ref<Record<string, unknown>[]>([])
const total = ref(0)
const loading = ref(false)
const trend = ref<Record<string, unknown>[]>([])

const query = reactive({ metricName: '', limit: 100, pageNum: 1, pageSize: 10 })

const trendPoints = computed(() => {
  const data = trend.value
  if (!data.length) return []
  const vals = data.map((d) => Number(d.metricValue) || 0)
  let mn = Math.min(...vals)
  let mx = Math.max(...vals)
  if (mn === mx) { mn -= 1; mx += 1 }
  const span = mx - mn
  return data.map((d, i) => {
    const x = PAD + (data.length === 1 ? (W - 2 * PAD) / 2 : (i * (W - 2 * PAD)) / (data.length - 1))
    const y = H - PAD - ((Number(d.metricValue) || 0) - mn) / span * (H - 2 * PAD)
    return { x, y, value: d.metricValue, label: d.issueDate }
  })
})
const linePoints = computed(() => trendPoints.value.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' '))
const minV = computed(() => trend.value.length ? Math.min(...trend.value.map((d) => Number(d.metricValue) || 0)).toFixed(2) : '-')
const maxV = computed(() => trend.value.length ? Math.max(...trend.value.map((d) => Number(d.metricValue) || 0)).toFixed(2) : '-')
const avgV = computed(() => {
  if (!trend.value.length) return '-'
  const s = trend.value.reduce((a, d) => a + (Number(d.metricValue) || 0), 0)
  return (s / trend.value.length).toFixed(2)
})

const loadNames = async () => {
  try {
    const res = await metricNames()
    names.value = (res.data as string[]) || []
  } catch { /* 拦截器已提示 */ }
}
const loadTrend = async () => {
  try {
    const res = await metricTrend({ metricName: query.metricName || undefined, limit: query.limit })
    trend.value = (res.data as Record<string, unknown>[]) || []
  } catch { /* ignore */ }
}
const loadPage = async () => {
  loading.value = true
  try {
    const res = await metricPage({ pageNum: query.pageNum, pageSize: query.pageSize, metricName: query.metricName || undefined })
    rows.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
const loadNamesAndPage = async () => {
  await loadNames()
  await loadTrend()
  await loadPage()
}
const onPage = (p: number) => { query.pageNum = p; loadPage() }

onMounted(loadNamesAndPage)
</script>

<style scoped>
.metric-page { display: flex; flex-direction: column; gap: 14px; }
.filter-card, .chart-card, .table-card { border-radius: 14px; border: 1px solid rgba(47,123,255,.12); }
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.tip { margin-left: auto; font-size: 12px; color: #94a3b8; }
.card-title { font-weight: 600; color: #1e293b; }
.chart-wrap { padding: 6px 8px 0; }
.trend-svg { width: 100%; height: 260px; display: block; }
.chart-meta { display: flex; gap: 22px; padding: 8px 12px 2px; color: #64748b; font-size: 13px; }
.chart-meta b { color: #2f7bff; margin-left: 4px; }
.num { font-variant-numeric: tabular-nums; font-weight: 600; color: #0f172a; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
</style>
