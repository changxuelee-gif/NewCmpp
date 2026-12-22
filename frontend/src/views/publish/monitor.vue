<template>
  <div class="publish-monitor-page">
    <!-- 统计卡片 -->
    <el-row :gutter="16">
      <el-col :span="6">
        <el-card shadow="never" class="stat-card glass-card">
          <div class="stat-label">累计访问 PV</div>
          <div class="stat-value">{{ stats.totalPv ?? 0 }}</div>
          <div class="stat-sub">前台匿名渲染总次数</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never" class="stat-card glass-card">
          <div class="stat-label">今日 PV</div>
          <div class="stat-value">{{ stats.todayPv ?? 0 }}</div>
          <div class="stat-sub">当日 00:00 起</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never" class="stat-card glass-card">
          <div class="stat-label">平均渲染耗时</div>
          <div class="stat-value">{{ stats.avgCostMs ?? 0 }}<span class="unit">ms</span></div>
          <div class="stat-sub">含数据池脚本与 FreeMarker</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never" class="stat-card glass-card">
          <div class="stat-label">缓存命中率</div>
          <div class="stat-value">{{ stats.cacheHitRate ?? 0 }}<span class="unit">%</span></div>
          <div class="stat-sub">本地 TTL 缓存命中占比</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 近 7 天趋势 -->
    <el-card shadow="never" class="glass-card" style="margin-top:16px">
      <template #header><b>近 7 天访问趋势</b></template>
      <div class="trend">
        <div v-for="d in stats.daily || []" :key="d.d" class="trend-item">
          <div class="bar-wrap">
            <div class="bar" :style="{ height: barHeight(d.pv) + 'px' }" :title="`PV ${d.pv}`"></div>
          </div>
          <div class="trend-pv">{{ d.pv }}</div>
          <div class="trend-date">{{ String(d.d).slice(5) }}</div>
        </div>
        <el-empty v-if="!(stats.daily && stats.daily.length)" description="暂无访问数据" :image-size="60" />
      </div>
    </el-card>

    <!-- 缓存状态 -->
    <el-card shadow="never" class="glass-card" style="margin-top:16px">
      <template #header>
        <div class="card-head">
          <b>页面缓存状态(本地 TTL)</b>
          <el-button type="danger" size="small" :icon="Delete" @click="onEvictAll">清空全部缓存</el-button>
        </div>
      </template>
      <el-table :data="cacheList" stripe size="small">
        <el-table-column prop="pageCode" label="页面编码" width="180" show-overflow-tooltip />
        <el-table-column prop="cacheKey" label="缓存键" min-width="240" show-overflow-tooltip />
        <el-table-column prop="ttlRemainingSeconds" label="剩余 TTL(s)" width="120" align="center" />
        <el-table-column prop="hits" label="命中次数" width="100" align="center" />
        <el-table-column prop="bytes" label="HTML 大小(字符)" width="130" align="center" />
        <template #empty>当前无缓存条目(页面未开启缓存或已过期)</template>
      </el-table>
    </el-card>

    <!-- 访问日志 -->
    <el-card shadow="never" class="glass-card" style="margin-top:16px">
      <template #header><b>前台访问日志</b></template>
      <el-table :data="logList" v-loading="logLoading" stripe size="small">
        <el-table-column prop="accessTime" label="访问时间" width="170" />
        <el-table-column prop="pageCode" label="页面编码" width="160" show-overflow-tooltip />
        <el-table-column prop="pageUrl" label="访问路径" min-width="200" show-overflow-tooltip />
        <el-table-column prop="clientIp" label="IP" width="130" />
        <el-table-column prop="costMs" label="耗时(ms)" width="100" align="center" />
        <el-table-column label="缓存" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.cacheHit === 1 ? 'success' : 'info'" size="small">{{ row.cacheHit === 1 ? '命中' : '未命中' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="statusCode" label="状态码" width="80" align="center" />
      </el-table>
      <el-pagination
        style="margin-top:14px;justify-content:flex-end"
        background layout="total, prev, pager, next"
        :total="logTotal" v-model:current-page="logQuery.pageNum" v-model:page-size="logQuery.pageSize"
        @current-change="loadLogs" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete } from '@element-plus/icons-vue'
import { monitorCache, monitorEvictAll, monitorAccessLog, monitorStats } from '@/api/publish'

// 阶段8 发布监控 开发者: licx 2026-12
const stats = ref<any>({})
const cacheList = ref<any[]>([])
const logList = ref<any[]>([])
const logTotal = ref(0)
const logLoading = ref(false)
const logQuery = reactive({ pageNum: 1, pageSize: 10 })

const loadStats = async () => {
  const res: any = await monitorStats()
  stats.value = res.data || {}
}
const loadCache = async () => {
  const res: any = await monitorCache()
  cacheList.value = res.data || []
}
const loadLogs = async () => {
  logLoading.value = true
  try {
    const res: any = await monitorAccessLog(logQuery)
    logList.value = res.data?.records || []
    logTotal.value = Number(res.data?.total || 0)
  } finally {
    logLoading.value = false
  }
}
const onEvictAll = async () => {
  await ElMessageBox.confirm('确认清空全部页面渲染缓存? 下次访问将重新渲染。', '清缓存', { type: 'warning' })
  const res: any = await monitorEvictAll()
  ElMessage.success(`已清空 ${res.data ?? 0} 条缓存`)
  loadCache()
}
const barHeight = (pv: number) => {
  const max = Math.max(1, ...(stats.value.daily || []).map((d: any) => Number(d.pv || 0)))
  return Math.max(4, Math.round((Number(pv || 0) / max) * 90))
}

onMounted(() => {
  loadStats()
  loadCache()
  loadLogs()
})
</script>

<style scoped>
.stat-card { border-radius: 14px; }
.stat-label { color: #64748b; font-size: 13px; }
.stat-value { font-size: 30px; font-weight: 700; color: #1e3a8a; margin: 8px 0 4px; }
.stat-value .unit { font-size: 14px; font-weight: 500; color: #94a3b8; margin-left: 4px; }
.stat-sub { color: #94a3b8; font-size: 12px; }
.card-head { display: flex; align-items: center; justify-content: space-between; }
.trend { display: flex; align-items: flex-end; gap: 18px; min-height: 130px; padding: 8px 4px; }
.trend-item { display: flex; flex-direction: column; align-items: center; gap: 4px; flex: 1; }
.bar-wrap { height: 100px; display: flex; align-items: flex-end; }
.bar { width: 26px; background: linear-gradient(180deg, #3b82f6, #60a5fa); border-radius: 6px 6px 0 0; min-height: 4px; }
.trend-pv { font-size: 12px; font-weight: 600; color: #1e293b; }
.trend-date { font-size: 11px; color: #94a3b8; }
</style>
