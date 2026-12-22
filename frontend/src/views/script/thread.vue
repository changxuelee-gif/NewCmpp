<template>
  <!-- 脚本线程管理(阶段18c-1): 对齐老系统 develop/script/scriptThreadMgr 列表/停止/详情 (licx 2026-12) -->
  <div class="thread-page">
    <el-card shadow="never" class="glass-card">
      <div class="toolbar">
        <div class="title">
          <el-icon><Monitor /></el-icon>
          <span>脚本线程管理</span>
          <el-tag size="small" type="danger" effect="dark" class="run-badge" v-if="runningCount > 0">
            {{ runningCount }} 个运行中
          </el-tag>
          <el-tag size="small" type="info" effect="plain" class="sub">单节点内存注册表 · 协作式中断 · 重启清空</el-tag>
        </div>
        <div class="actions">
          <el-switch v-model="autoRefresh" active-text="自动刷新" inline-prompt size="small" />
          <el-button :icon="Refresh" @click="loadList">刷新</el-button>
          <el-button type="primary" :icon="VideoPlay" @click="openSubmit">提交脚本</el-button>
        </div>
      </div>

      <el-alert type="info" :closable="false" show-icon class="bound-tip">
        <template #title>
          线程在当前应用节点内异步执行并保留结束态 10 分钟；点“停止”通过沙箱指令观察点协作式中断（纯 CPU 死循环另由指令计数超时兜底）。
          老系统 daemon 跨节点线程的 HTTP 合并/远程中断归入阶段10 物理拓扑（#49），本页仅覆盖本节点。
        </template>
      </el-alert>

      <!-- 筛选栏 -->
      <el-form :inline="true" class="filter-bar" @submit.prevent>
        <el-form-item label="节点ID">
          <el-input v-model="nodeId" placeholder="留空=全部节点" clearable style="width: 150px" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 150px">
            <el-option label="运行中 RUNNING" value="RUNNING" />
            <el-option label="中断请求中 INTERRUPTED" value="INTERRUPTED" />
            <el-option label="已停止 KILLED" value="KILLED" />
            <el-option label="已完成 FINISHED" value="FINISHED" />
            <el-option label="异常/超时 ERROR" value="ERROR" />
          </el-select>
        </el-form-item>
        <el-form-item label="含已结束">
          <el-switch v-model="includeFinished" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
          <el-button :icon="RefreshLeft" @click="resetFilter">重置</el-button>
          <el-button type="danger" :icon="CircleClose" :disabled="!selectedActive.length" @click="batchInterrupt">
            批量停止{{ selectedActive.length ? `(${selectedActive.length})` : '' }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-table
        :data="filteredRows"
        v-loading="loading"
        stripe
        size="default"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="42" :selectable="(row: any) => isActive(row.status)" />
        <el-table-column label="线程 Key" min-width="210" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="key-cell" :title="row.key">{{ shortKey(row.key) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="节点" width="80" prop="nodeId" align="center" />
        <el-table-column label="脚本" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.scriptCode" class="code-cell">{{ row.scriptCode }}</span>
            <span v-else-if="row.scriptId">#{{ row.scriptId }}</span>
            <span v-else class="muted">临时脚本</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="100" prop="operatorName" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)" effect="dark">
              <span v-if="isActive(row.status)" class="dot" />{{ statusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="启动时间" width="168">
          <template #default="{ row }">{{ fmtTime(row.startTime) }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="92" align="right">
          <template #default="{ row }">{{ row.costMs != null ? row.costMs + ' ms' : '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="isActive(row.status)"
              size="small" type="danger" text :icon="VideoPause"
              @click="interruptOne(row)"
            >停止</el-button>
            <el-button size="small" type="primary" text :icon="View" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="当前节点暂无脚本线程（提交脚本后在此实时展示）" :image-size="80" />
        </template>
      </el-table>
    </el-card>

    <!-- 线程详情抽屉 -->
    <el-drawer v-model="detail.visible" title="脚本线程详情" size="620px" destroy-on-close>
      <div v-loading="detail.loading" class="detail-body">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="线程 Key">
            <span class="key-cell">{{ detail.data.key }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="statusType(detail.data.status)" effect="dark">{{ statusText(detail.data.status) }}</el-tag>
            <span class="cost">耗时 {{ detail.data.costMs ?? '—' }} ms</span>
          </el-descriptions-item>
          <el-descriptions-item label="节点 / 操作人">{{ detail.data.nodeId }} / {{ detail.data.operatorName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="类型 / 超时">{{ detail.data.triggerType || '—' }} / {{ detail.data.timeoutMs ?? '—' }} ms</el-descriptions-item>
          <el-descriptions-item label="启动时间">{{ fmtTime(detail.data.startTime) }}</el-descriptions-item>
          <el-descriptions-item label="结束时间">{{ fmtTime(detail.data.endTime) }}</el-descriptions-item>
          <el-descriptions-item label="中断人 / 时间">
            {{ detail.data.interruptBy || '—' }}<span v-if="detail.data.interruptTime"> / {{ fmtTime(detail.data.interruptTime) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="执行日志ID">{{ detail.data.execLogId || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="detail-section">
          <div class="detail-label">脚本源码</div>
          <pre class="log-pre code-pre">{{ detail.data.scriptContent || '—' }}</pre>
        </div>
        <div class="detail-section" v-if="detail.data.paramsJson">
          <div class="detail-label">入参 paramsJson</div>
          <pre class="log-pre">{{ pretty(detail.data.paramsJson) }}</pre>
        </div>
        <div class="detail-section" v-if="detail.data.stdoutText">
          <div class="detail-label">控制台输出</div>
          <pre class="log-pre">{{ detail.data.stdoutText }}</pre>
        </div>
        <div class="detail-section" v-if="detail.data.resultSummary">
          <div class="detail-label">结果摘要</div>
          <pre class="log-pre result-pre">{{ detail.data.resultSummary }}</pre>
        </div>
        <div class="detail-section" v-if="detail.data.errorMessage">
          <div class="detail-label err-label">错误 / 中断信息</div>
          <pre class="log-pre err-pre">{{ detail.data.errorMessage }}</pre>
        </div>
      </div>
    </el-drawer>

    <!-- 异步提交脚本对话框 -->
    <el-dialog v-model="submit.visible" title="异步提交脚本（线程执行）" width="720px" destroy-on-close>
      <el-form label-width="92px">
        <el-form-item label="节点ID">
          <el-input v-model="submit.nodeId" placeholder="留空使用会话当前节点" style="width: 200px" />
        </el-form-item>
        <el-form-item label="超时(ms)">
          <el-input-number v-model="submit.timeoutMs" :min="500" :max="30000" :step="500" />
          <span class="hint">指令计数上限按超时换算，死循环会被沙箱终止</span>
        </el-form-item>
        <el-form-item label="脚本源码">
          <textarea v-model="submit.code" class="submit-area" spellcheck="false" placeholder="// 异步执行, 提交后可在列表轮询状态并停止"></textarea>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submit.visible = false">取消</el-button>
        <el-button type="primary" :loading="submit.loading" @click="doSubmit">提交执行</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Monitor, Refresh, Search, RefreshLeft, VideoPlay, VideoPause, View, CircleClose } from '@element-plus/icons-vue'
import { useNodeStore } from '@/stores/node'
import {
  scriptThreadList, scriptThreadDetail, scriptThreadInterrupt,
  scriptThreadRunningCount, scriptThreadSubmit
} from '@/api/script'

// 阶段18c-1 脚本线程管理(设计时, 复用 script:exec:run 权限)
const nodeStore = useNodeStore()
const loading = ref(false)
const rows = ref<any[]>([])
const runningCount = ref(0)
const autoRefresh = ref(true)
const includeFinished = ref(true)
const nodeId = ref('')
const statusFilter = ref('')
const selected = ref<any[]>([])
let timer: ReturnType<typeof setInterval> | null = null

const detail = reactive({ visible: false, loading: false, data: {} as any })
const submit = reactive({ visible: false, loading: false, nodeId: '', timeoutMs: 5000, code: '' })

const ACTIVE = ['RUNNING', 'INTERRUPTED']
function isActive(s?: string) {
  return ACTIVE.includes(s || '')
}

const filteredRows = computed(() => {
  if (!statusFilter.value) return rows.value
  return rows.value.filter((r) => r.status === statusFilter.value)
})
const selectedActive = computed(() => selected.value.filter((r) => isActive(r.status)))

async function loadList(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await scriptThreadList({
      nodeId: nodeId.value || undefined,
      includeFinished: includeFinished.value
    })
    rows.value = res.data || []
    const rc = await scriptThreadRunningCount()
    runningCount.value = Number(rc.data?.running || 0)
  } catch {
    if (!silent) ElMessage.error('线程列表加载失败')
  } finally {
    loading.value = false
  }
}

function resetFilter() {
  nodeId.value = nodeStore.currentNodeId && nodeStore.currentNodeId !== '0' ? String(nodeStore.currentNodeId) : ''
  statusFilter.value = ''
  includeFinished.value = true
  loadList()
}

function onSelectionChange(val: any[]) {
  selected.value = val
}

async function interruptOne(row: any) {
  try {
    await ElMessageBox.confirm(`确认停止线程 ${shortKey(row.key)} ？将发送协作式中断请求。`, '停止脚本线程', {
      type: 'warning', confirmButtonText: '停止', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  const res = await scriptThreadInterrupt(row.key)
  ElMessage.success(`已发送停止请求，命中 ${res.data?.hit ?? 0} 个线程`)
  loadList(true)
}

async function batchInterrupt() {
  const keys = selectedActive.value.map((r) => r.key).join(',')
  if (!keys) return
  try {
    await ElMessageBox.confirm(`确认批量停止选中的 ${selectedActive.value.length} 个运行中线程？`, '批量停止', {
      type: 'warning', confirmButtonText: '全部停止', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  const res = await scriptThreadInterrupt(keys)
  ElMessage.success(`批量停止完成，命中 ${res.data?.hit ?? 0} 个线程`)
  loadList(true)
}

async function openDetail(row: any) {
  detail.visible = true
  detail.loading = true
  detail.data = {}
  try {
    const res = await scriptThreadDetail(row.key)
    detail.data = res.data || row
  } catch {
    ElMessage.error('线程详情加载失败')
  } finally {
    detail.loading = false
  }
}

function openSubmit() {
  submit.nodeId = nodeId.value || (nodeStore.currentNodeId && nodeStore.currentNodeId !== '0' ? String(nodeStore.currentNodeId) : '')
  submit.timeoutMs = 5000
  submit.code = '// 异步线程示例: 调用内置插件\nvar r = coder.md5Encode("hello");\nJSON.stringify({ md5: r, time: date.now() });'
  submit.visible = true
}

async function doSubmit() {
  if (!submit.code.trim()) {
    ElMessage.warning('请填写脚本源码')
    return
  }
  submit.loading = true
  try {
    const res = await scriptThreadSubmit({
      code: submit.code,
      timeoutMs: submit.timeoutMs,
      nodeId: submit.nodeId ? Number(submit.nodeId) : undefined,
      triggerType: 'DEBUG'
    })
    ElMessage.success(`已提交，线程 Key：${res.data?.key || ''}`)
    submit.visible = false
    includeFinished.value = true
    loadList(true)
  } catch {
    ElMessage.error('提交失败')
  } finally {
    submit.loading = false
  }
}

function statusType(s?: string) {
  switch (s) {
    case 'RUNNING': return 'primary'
    case 'INTERRUPTED': return 'warning'
    case 'KILLED': return 'danger'
    case 'FINISHED': return 'success'
    case 'ERROR': return 'danger'
    default: return 'info'
  }
}
function statusText(s?: string) {
  return { RUNNING: '运行中', INTERRUPTED: '中断请求中', KILLED: '已停止', FINISHED: '已完成', ERROR: '异常/超时' }[s || ''] || s || '—'
}
function shortKey(k?: string) {
  if (!k) return '—'
  return k.length > 26 ? k.slice(0, 26) + '…' : k
}
function pretty(json?: string) {
  if (!json) return ''
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}
function fmtTime(v: any) {
  if (!v) return '—'
  const d = new Date(typeof v === 'number' ? v : String(v).replace(' ', 'T'))
  if (isNaN(d.getTime())) return String(v)
  const p = (x: number) => String(x).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

function startTimer() {
  stopTimer()
  timer = setInterval(() => {
    if (autoRefresh.value) loadList(true)
  }, 2500)
}
function stopTimer() {
  if (timer) { clearInterval(timer); timer = null }
}

onMounted(async () => {
  try { await nodeStore.init() } catch { /* 设计时无节点上下文也可查看全部 */ }
  if (nodeStore.currentNodeId && nodeStore.currentNodeId !== '0') {
    nodeId.value = String(nodeStore.currentNodeId)
  }
  await loadList()
  startTimer()
})
onBeforeUnmount(stopTimer)
</script>

<style scoped>
.thread-page { padding: 16px; }
.glass-card { border-radius: 14px; border: 1px solid rgba(64, 158, 255, 0.12); }
.toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #1f2d3d; }
.run-badge { margin-left: 4px; }
.sub { font-weight: 400; }
.actions { display: flex; align-items: center; gap: 12px; }
.bound-tip { margin-bottom: 12px; }
.filter-bar { margin-bottom: 4px; }
.key-cell { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; color: #1d4ed8; }
.code-cell { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12.5px; color: #0f766e; }
.muted { color: #94a3b8; font-size: 12px; }
.dot { display: inline-block; width: 6px; height: 6px; border-radius: 50%; background: #fff; margin-right: 4px; animation: blink 1s infinite; }
@keyframes blink { 50% { opacity: 0.3; } }
.detail-body { padding: 0 16px 16px; }
.cost { margin-left: 10px; font-size: 12px; color: #64748b; }
.detail-section { margin-top: 14px; }
.detail-label { font-size: 13px; font-weight: 700; color: #334155; margin-bottom: 6px; }
.err-label { color: #dc2626; }
.log-pre {
  background: #0f172a; color: #dbeafe; border-radius: 10px; padding: 10px 12px;
  font-size: 12px; line-height: 1.6; max-height: 240px; overflow: auto; white-space: pre-wrap; word-break: break-all; margin: 0;
}
.code-pre { color: #a7f3d0; }
.result-pre { color: #86efac; }
.err-pre { background: #3b1212; color: #fecaca; }
.submit-area {
  width: 100%; min-height: 220px; resize: vertical; border: 1px solid #dcdfe6; border-radius: 8px;
  background: #0f172a; color: #e2e8f0; padding: 12px; font-family: Menlo, Consolas, monospace; font-size: 13px; line-height: 1.7;
}
.hint { color: #909399; font-size: 12px; margin-left: 10px; }
</style>
