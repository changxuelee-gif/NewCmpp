<template>
  <!-- 运行时门户-脚本执行日志(阶段18b): 对齐老 runtime/script/searchlog.ftl (licx 2026-12) -->
  <div class="rt-page script-log-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><Document /></el-icon>
          <span>脚本执行日志</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">当前节点脚本 DEBUG/RUN 执行记录</el-tag>
        </div>
        <el-button :icon="Refresh" @click="loadList">刷新</el-button>
      </div>

      <!-- 筛选栏: 对齐老页面 时间范围 + 关键词 + 状态/类型 -->
      <el-form :inline="true" class="filter-bar" @submit.prevent>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px">
            <el-option label="成功 SUCCESS" value="SUCCESS" />
            <el-option label="失败 FAIL" value="FAIL" />
            <el-option label="超时 TIMEOUT" value="TIMEOUT" />
          </el-select>
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="query.triggerType" placeholder="全部类型" clearable style="width: 120px">
            <el-option label="调试 DEBUG" value="DEBUG" />
            <el-option label="运行 RUN" value="RUN" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="query.keyword" placeholder="脚本编码 / 错误 / 输出" clearable style="width: 220px" @keyup.enter="onSearch" />
        </el-form-item>
        <el-form-item label="时间">
          <el-date-picker
            v-model="dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="records" v-loading="loading" stripe size="default">
        <el-table-column label="执行时间" width="168">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="脚本编码" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="code-cell">{{ row.scriptCode || (row.scriptId ? '#' + row.scriptId : '临时脚本') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="版本" width="70" prop="versionNo" />
        <el-table-column label="类型" width="84">
          <template #default="{ row }">
            <el-tag size="small" :type="row.triggerType === 'RUN' ? 'warning' : 'info'" effect="plain">
              {{ row.triggerType || '—' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)" effect="dark">{{ row.status || '—' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="110" prop="operatorName" />
        <el-table-column label="耗时" width="96">
          <template #default="{ row }">{{ row.costMs != null ? row.costMs + ' ms' : '—' }}</template>
        </el-table-column>
        <el-table-column label="错误摘要" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="{ 'err-text': row.status === 'FAIL' || row.status === 'TIMEOUT' }">
              {{ row.errorMessage || '—' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="当前节点暂无脚本执行日志" :image-size="80" />
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :page-sizes="[12, 24, 48]"
          @current-change="loadList"
          @size-change="loadList"
        />
      </div>
    </el-card>

    <!-- 日志详情抽屉 -->
    <el-drawer v-model="detail.visible" title="脚本执行日志详情" size="560px" destroy-on-close>
      <div v-loading="detail.loading" class="detail-body">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="执行时间">{{ formatTime(detail.data.createTime) }}</el-descriptions-item>
          <el-descriptions-item label="脚本编码">{{ detail.data.scriptCode || (detail.data.scriptId ? '#' + detail.data.scriptId : '临时脚本') }}</el-descriptions-item>
          <el-descriptions-item label="版本 / 类型">{{ detail.data.versionNo || '—' }} / {{ detail.data.triggerType }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="statusType(detail.data.status)" effect="dark">{{ detail.data.status }}</el-tag>
            <span class="cost">耗时 {{ detail.data.costMs ?? '—' }} ms</span>
          </el-descriptions-item>
          <el-descriptions-item label="操作人">{{ detail.data.operatorName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="节点ID">{{ detail.data.nodeId || '—(历史日志)' }}</el-descriptions-item>
        </el-descriptions>

        <div class="detail-section">
          <div class="detail-label">入参 paramsJson</div>
          <pre class="log-pre">{{ pretty(detail.data.paramsJson) || '—' }}</pre>
        </div>
        <div class="detail-section">
          <div class="detail-label">控制台输出 stdout</div>
          <pre class="log-pre">{{ detail.data.stdoutText || '—' }}</pre>
        </div>
        <div class="detail-section">
          <div class="detail-label">返回结果 result</div>
          <pre class="log-pre">{{ detail.data.resultText || '—' }}</pre>
        </div>
        <div v-if="detail.data.errorMessage" class="detail-section">
          <div class="detail-label err-label">错误信息</div>
          <pre class="log-pre err-pre">{{ detail.data.errorMessage }}</pre>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, Refresh, Search, RefreshLeft } from '@element-plus/icons-vue'
import { useNodeStore } from '@/stores/node'
import { rtScriptLogPage, rtScriptLogDetail, type RtScriptExecLog } from '@/api/portalRuntime'

// 运行时脚本执行日志(阶段18b): 登录即可, 后端 /portal/runtime/script-logs 按节点授权
const route = useRoute()
const nodeStore = useNodeStore()
const loading = ref(false)
const records = ref<RtScriptExecLog[]>([])
const total = ref(0)
const dateRange = ref<[string, string] | null>(null)
const query = reactive({
  pageNum: 1,
  pageSize: 12,
  status: '',
  triggerType: '',
  keyword: ''
})

const detail = reactive({
  visible: false,
  loading: false,
  data: {} as RtScriptExecLog
})

function nodeIdParam() {
  const n = nodeStore.currentNodeId
  return n && n !== '0' ? n : undefined
}

async function loadList() {
  loading.value = true
  try {
    const res = await rtScriptLogPage({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      nodeId: nodeIdParam(),
      status: query.status || undefined,
      triggerType: query.triggerType || undefined,
      keyword: query.keyword || undefined,
      beginTime: dateRange.value?.[0] || undefined,
      endTime: dateRange.value?.[1] || undefined
    })
    records.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.pageNum = 1
  loadList()
}
function onReset() {
  query.status = ''
  query.triggerType = ''
  query.keyword = ''
  dateRange.value = null
  query.pageNum = 1
  loadList()
}

async function openDetail(row: RtScriptExecLog) {
  detail.visible = true
  detail.loading = true
  detail.data = {}
  try {
    const res = await rtScriptLogDetail(row.id!)
    detail.data = res.data || row
  } catch {
    ElMessage.error('日志详情加载失败')
  } finally {
    detail.loading = false
  }
}

function statusType(s?: string) {
  if (s === 'SUCCESS') return 'success'
  if (s === 'FAIL') return 'danger'
  if (s === 'TIMEOUT') return 'warning'
  return 'info'
}

function pretty(json?: string) {
  if (!json) return ''
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}

function formatTime(v: any) {
  if (!v) return ''
  const n = Number(v)
  const d = isNaN(n) ? new Date(v) : new Date(n)
  if (isNaN(d.getTime())) return String(v)
  const p = (x: number) => String(x).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

watch(() => nodeStore.currentNodeId, () => {
  query.pageNum = 1
  loadList()
})

function applyRouteQuery() {
  const q = route.query
  query.status = typeof q.status === 'string' && q.status ? q.status.toUpperCase() : ''
  query.triggerType = typeof q.triggerType === 'string' && q.triggerType ? q.triggerType.toUpperCase() : ''
  query.keyword = typeof q.keyword === 'string' && q.keyword ? q.keyword : ''
  if (typeof q.beginTime === 'string' && typeof q.endTime === 'string' && q.beginTime && q.endTime) {
    dateRange.value = [q.beginTime, q.endTime]
  } else {
    dateRange.value = null
  }
}

onMounted(async () => {
  await nodeStore.init()
  // 阶段18b: 支持 URL 深链筛选(对齐老 runtime/getScriptLog.jhtml?nodeId&beginTime&search)
  applyRouteQuery()
  await loadList()
})

// 同组件内 query 变化(浏览器前进/后退、深链跳转)时重新应用筛选并查询
watch(() => route.query, () => {
  applyRouteQuery()
  query.pageNum = 1
  loadList()
})
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.filter-bar { margin-bottom: 6px; }
.code-cell { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12.5px; color: #1d4ed8; }
.err-text { color: #dc2626; font-size: 12.5px; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
.detail-body { padding: 0 16px 16px; }
.cost { margin-left: 10px; font-size: 12px; color: #64748b; }
.detail-section { margin-top: 14px; }
.detail-label { font-size: 13px; font-weight: 700; color: #334155; margin-bottom: 6px; }
.err-label { color: #dc2626; }
.log-pre {
  background: #0f172a; color: #dbeafe; border-radius: 10px; padding: 10px 12px;
  font-size: 12px; line-height: 1.6; max-height: 220px; overflow: auto; white-space: pre-wrap; word-break: break-all;
  margin: 0;
}
.err-pre { background: #3b1212; color: #fecaca; }
</style>
