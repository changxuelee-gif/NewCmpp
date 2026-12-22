<template>
  <div class="task-page">
    <!-- 统计卡片 -->
    <div class="stat-row">
      <div class="stat-card" v-for="c in statCards" :key="c.label">
        <div class="stat-ic" :style="{ background: c.bg }"><el-icon><component :is="c.icon" /></el-icon></div>
        <div class="stat-body">
          <div class="stat-val">{{ c.value }}</div>
          <div class="stat-label">{{ c.label }}</div>
        </div>
      </div>
    </div>

    <!-- 工具栏 -->
    <el-card shadow="never" class="bar-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="任务名称 / 编码 / Cron" clearable style="width: 230px" @keyup.enter="onSearch" />
        <el-select v-model="query.status" placeholder="状态" clearable style="width: 120px">
          <el-option :value="1" label="启用" />
          <el-option :value="0" label="停用" />
        </el-select>
        <el-select v-model="query.source" placeholder="来源" clearable style="width: 130px">
          <el-option value="manual" label="手工新建" />
          <el-option value="legacy_import" label="旧归档导入" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
        <div class="spacer" />
        <el-button :icon="Document" @click="openAllLogs">全部执行日志</el-button>
        <el-button type="warning" :icon="Upload" @click="onImportLegacy">从旧归档导入</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新增任务</el-button>
      </div>
    </el-card>

    <!-- 任务表 -->
    <el-card shadow="never" class="table-card">
      <el-table :data="rows" v-loading="loading" stripe size="default" style="width: 100%">
        <el-table-column prop="id" label="ID" width="170" show-overflow-tooltip />
        <el-table-column label="任务" min-width="200">
          <template #default="{ row }">
            <div class="t-name">{{ row.taskName }}</div>
            <div class="t-sub">{{ row.taskCode || '—' }} · 组 {{ row.taskGroup }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="cronExpr" label="Cron (Spring 6字段)" min-width="170" show-overflow-tooltip />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="toggleStatus(row)" />
          </template>
        </el-table-column>
        <el-table-column label="最近 / 下次触发" width="175">
          <template #default="{ row }">
            <div class="t-time">最近：{{ fmt(row.lastFireTime) }}</div>
            <div class="t-time muted">下次：{{ fmt(row.nextFireTime) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="成功/失败" width="100" align="center">
          <template #default="{ row }">
            <span class="ok">{{ row.successCount || 0 }}</span> / <span class="bad">{{ row.failCount || 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="来源" width="105" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.source === 'legacy_import' ? 'warning' : 'info'">
              {{ row.source === 'legacy_import' ? '旧归档' : '手工' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="250" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" :icon="VideoPlay" @click="onRun(row)">执行</el-button>
            <el-button link type="primary" :icon="Document" @click="openTaskLogs(row)">日志</el-button>
            <el-button link type="primary" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" :icon="Delete" @click="onRemove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, sizes, prev, pager, next" :total="total"
                       :page-sizes="[10, 20, 50]" :page-size="query.pageSize" :current-page="query.pageNum"
                       @current-change="onPage" @size-change="onSize" />
      </div>
    </el-card>

    <!-- 新增/编辑对话框 -->
    <el-dialog v-model="formDialog.visible" :title="formDialog.isEdit ? '编辑定时任务' : '新增定时任务'" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="118px">
        <el-row :gutter="14">
          <el-col :span="12">
            <el-form-item label="任务名称" prop="taskName">
              <el-input v-model="form.taskName" placeholder="如: 每日内容统计" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="任务组">
              <el-input v-model="form.taskGroup" placeholder="DEFAULT" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="业务编码">
              <el-input v-model="form.taskCode" placeholder="可选, 唯一" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="Cron 表达式" prop="cronExpr">
              <el-input v-model="form.cronExpr" placeholder="Spring 6 字段: 秒 分 时 日 月 周, 例 0 */5 * * * *" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="常用表达式">
              <el-button v-for="c in cronPresets" :key="c.expr" size="small" plain @click="form.cronExpr = c.expr">{{ c.label }}</el-button>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="绑定脚本">
              <el-select v-model="form.scriptId" clearable filterable placeholder="可选, 优先执行阶段7脚本中心的脚本" style="width: 100%">
                <el-option v-for="s in scriptOptions" :key="s.id" :label="`${s.scriptName} (${s.scriptCode || s.id})`" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="内联脚本源码">
              <el-input v-model="form.scriptContent" type="textarea" :rows="6"
                        placeholder="未绑定脚本时使用; JS 沙箱执行, 可 return 结果, 支持 log/string/date 等内置插件" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="执行参数 JSON">
              <el-input v-model="form.paramsJson" type="textarea" :rows="2" placeholder='{"name":"stage9"}' />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注">
              <el-input v-model="form.remark" type="textarea" :rows="2" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="formDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 执行日志抽屉 -->
    <el-drawer v-model="logDrawer.visible" :title="logDrawer.title" size="72%" destroy-on-close>
      <el-table :data="logRows" v-loading="logLoading" stripe size="small">
        <el-table-column prop="startTime" label="开始时间" width="170" />
        <el-table-column prop="triggerType" label="触发" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.triggerType === 'schedule' ? 'warning' : 'primary'">
              {{ row.triggerType === 'schedule' ? '调度' : '手动' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="logTagType(row.status)">{{ logStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="90" align="right">
          <template #default="{ row }">{{ fmtCost(row.costMs) }}</template>
        </el-table-column>
        <el-table-column prop="resultText" label="结果" min-width="220" show-overflow-tooltip />
        <el-table-column prop="errorMessage" label="异常" min-width="200" show-overflow-tooltip />
        <el-table-column prop="operator" label="操作人" width="90" />
        <el-table-column label="详情" width="70" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openLogDetail(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, prev, pager, next" :total="logTotal"
                       :page-size="logQuery.pageSize" :current-page="logQuery.pageNum" @current-change="onLogPage" />
      </div>
    </el-drawer>

    <!-- 日志详情对话框 -->
    <el-dialog v-model="detailDialog.visible" title="执行详情" width="680px">
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="状态">
          <el-tag size="small" :type="logTagType(detailDialog.status)">{{ logStatusText(detailDialog.status) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="耗时">{{ fmtCost(detailDialog.costMs) }}</el-descriptions-item>
        <el-descriptions-item label="开始时间" :span="2">{{ detailDialog.startTime }}</el-descriptions-item>
      </el-descriptions>
      <div class="detail-block">
        <div class="detail-label">执行结果</div>
        <pre class="detail-pre">{{ detailDialog.resultText || '（无返回值）' }}</pre>
      </div>
      <div class="detail-block" v-if="detailDialog.errorMessage">
        <div class="detail-label bad">异常信息</div>
        <pre class="detail-pre err">{{ detailDialog.errorMessage }}</pre>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
// 阶段9a 定时任务调度中心  开发者: licx 2026-12
import { computed, onMounted, reactive, ref } from 'vue'
import { Search, Refresh, Plus, Upload, Document, VideoPlay, Edit, Delete, Timer, CircleCheck, CircleClose, Clock } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import request from '@/utils/request'
import {
  taskPage, taskStats, taskCreate, taskUpdate, taskRemove, taskEnable, taskDisable,
  taskRun, taskLogs, taskAllLogs, taskImportLegacy
} from '@/api/schedule'

const loading = ref(false)
const rows = ref<any[]>([])
const total = ref(0)
const stats = ref<Record<string, number>>({ total: 0, enabled: 0, running: 0, todayLogs: 0, failedLogs: 0 })
const query = reactive({ keyword: '', status: undefined as number | undefined, source: '', pageNum: 1, pageSize: 10 })

const statCards = computed(() => [
  { label: '任务总数', value: stats.value.total, icon: Timer, bg: 'linear-gradient(135deg,#2f7bff,#5aa0ff)' },
  { label: '启用中', value: stats.value.enabled, icon: CircleCheck, bg: 'linear-gradient(135deg,#16a34a,#4ade80)' },
  { label: '调度活跃', value: stats.value.running, icon: Clock, bg: 'linear-gradient(135deg,#7c3aed,#a78bfa)' },
  { label: '今日执行', value: stats.value.todayLogs, icon: VideoPlay, bg: 'linear-gradient(135deg,#0891b2,#22d3ee)' },
  { label: '累计失败', value: stats.value.failedLogs, icon: CircleClose, bg: 'linear-gradient(135deg,#dc2626,#f87171)' }
])

const cronPresets = [
  { label: '每分钟', expr: '0 * * * * *' },
  { label: '每5分钟', expr: '0 */5 * * * *' },
  { label: '每小时', expr: '0 0 * * * *' },
  { label: '每天0点', expr: '0 0 0 * * *' },
  { label: '每天2点', expr: '0 0 2 * * *' },
  { label: '每周一0点', expr: '0 0 0 * * MON' }
]

// ---------- 列表 ----------
const loadStats = async () => {
  try { const res = await taskStats(); stats.value = res.data || stats.value } catch { /* ignore */ }
}
const loadList = async () => {
  loading.value = true
  try {
    const res = await taskPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      keyword: query.keyword || undefined, status: query.status, source: query.source || undefined
    })
    rows.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally { loading.value = false }
}
const onSearch = () => { query.pageNum = 1; loadList() }
const onReset = () => { query.keyword = ''; query.status = undefined; query.source = ''; query.pageNum = 1; loadList() }
const onPage = (p: number) => { query.pageNum = p; loadList() }
const onSize = (s: number) => { query.pageSize = s; query.pageNum = 1; loadList() }

// ---------- 新增/编辑 ----------
const formRef = ref<FormInstance>()
const saving = ref(false)
const formDialog = reactive({ visible: false, isEdit: false })
const scriptOptions = ref<any[]>([])
const emptyForm = () => ({
  id: undefined as number | undefined, taskName: '', taskGroup: 'DEFAULT', taskCode: '',
  cronExpr: '', taskType: 1, scriptId: undefined as number | undefined, scriptContent: '',
  paramsJson: '{}', status: 0, remark: ''
})
const form = reactive(emptyForm())
const rules: FormRules = {
  taskName: [{ required: true, message: '请输入任务名称', trigger: 'blur' }],
  cronExpr: [
    { required: true, message: '请输入 Cron 表达式', trigger: 'blur' },
    { pattern: /^\S+\s+\S+\s+\S+\s+\S+\s+\S+\s+\S+$/, message: 'Spring Cron 需为 6 段(秒 分 时 日 月 周)', trigger: 'blur' }
  ]
}

const loadScriptOptions = async () => {
  try {
    const res = await request.get('/script/def/page', { params: { pageNum: 1, pageSize: 200 } })
    scriptOptions.value = res.data?.records || []
  } catch { scriptOptions.value = [] }
}
const openCreate = () => {
  Object.assign(form, emptyForm())
  formDialog.isEdit = false
  formDialog.visible = true
}
const openEdit = async (row: any) => {
  Object.assign(form, emptyForm())
  try {
    const res = await taskDetail(row.id)
    Object.assign(form, res.data || {})
  } catch { Object.assign(form, row) }
  formDialog.isEdit = true
  formDialog.visible = true
}
const onSave = async () => {
  await formRef.value?.validate()
  if (form.paramsJson && form.paramsJson.trim()) {
    try { JSON.parse(form.paramsJson) } catch { ElMessage.error('执行参数 JSON 格式不正确'); return }
  }
  saving.value = true
  try {
    if (formDialog.isEdit) { await taskUpdate(form); ElMessage.success('任务已更新') }
    else { await taskCreate(form); ElMessage.success('任务已创建') }
    formDialog.visible = false
    await loadList(); await loadStats()
  } finally { saving.value = false }
}

// ---------- 启停/执行/删除/导入 ----------
const toggleStatus = async (row: any) => {
  const next = row.status === 1 ? 0 : 1
  try {
    if (next === 1) { await taskEnable(row.id); ElMessage.success('已启用并注册 Cron 调度') }
    else { await taskDisable(row.id); ElMessage.success('已停用并取消调度') }
    await loadList(); await loadStats()
  } catch { await loadList() }
}
const onRun = async (row: any) => {
  try {
    await ElMessageBox.confirm(`立即手动执行任务「${row.taskName}」?`, '手动执行', { type: 'info' })
  } catch { return }
  const loading = ElMessage({ message: '正在执行...', type: 'info', duration: 0 })
  try {
    const res = await taskRun(row.id)
    const log = res.data
    loading.close()
    if (log.status === 'success') ElMessage.success(`执行成功, 耗时 ${fmtCost(log.costMs)}`)
    else ElMessage.error(`执行失败: ${log.errorMessage || '见日志'}`)
    await loadList(); await loadStats()
    openTaskLogs(row)
  } catch { loading.close() }
}
const onRemove = async (row: any) => {
  try {
    await ElMessageBox.confirm(`确认删除任务「${row.taskName}」? 调度将同步取消。`, '删除确认', { type: 'warning' })
  } catch { return }
  await taskRemove(row.id)
  ElMessage.success('已删除')
  await loadList(); await loadStats()
}
const onImportLegacy = async () => {
  try {
    await ElMessageBox.confirm(
      '将从阶段6归档的旧 cmpp_task(477 条)导入为可执行任务。导入后一律为「停用」状态, 需校正为 Spring 6 段 Cron 并绑定脚本后再启用。是否继续?',
      '从旧归档导入', { type: 'warning', confirmButtonText: '开始导入' })
  } catch { return }
  const res = await taskImportLegacy()
  const r = res.data || {}
  ElMessage.success(`导入完成: 共 ${r.total} 条, 新增 ${r.created}, 跳过(已存在) ${r.skipped}`)
  await loadList(); await loadStats()
}

// ---------- 日志抽屉 ----------
const logDrawer = reactive({ visible: false, title: '' })
const logRows = ref<any[]>([])
const logTotal = ref(0)
const logLoading = ref(false)
const logQuery = reactive({ taskId: undefined as number | undefined, pageNum: 1, pageSize: 10 })
const openTaskLogs = (row: any) => {
  logQuery.taskId = row.id; logQuery.pageNum = 1
  logDrawer.title = `执行日志 · ${row.taskName}`
  logDrawer.visible = true
  loadLogs()
}
const openAllLogs = () => {
  logQuery.taskId = undefined; logQuery.pageNum = 1
  logDrawer.title = '全部任务执行日志'
  logDrawer.visible = true
  loadLogs()
}
const loadLogs = async () => {
  logLoading.value = true
  try {
    const res = logQuery.taskId != null
      ? await taskLogs(logQuery.taskId, { pageNum: logQuery.pageNum, pageSize: logQuery.pageSize })
      : await taskAllLogs({ pageNum: logQuery.pageNum, pageSize: logQuery.pageSize })
    logRows.value = res.data?.records || []
    logTotal.value = Number(res.data?.total || 0)
  } finally { logLoading.value = false }
}
const onLogPage = (p: number) => { logQuery.pageNum = p; loadLogs() }

const detailDialog = reactive({ visible: false, status: '', costMs: 0, startTime: '', resultText: '', errorMessage: '' })
const openLogDetail = (row: any) => {
  Object.assign(detailDialog, {
    visible: true, status: row.status, costMs: row.costMs, startTime: row.startTime,
    resultText: row.resultText, errorMessage: row.errorMessage
  })
}

// ---------- 格式化 ----------
const fmt = (t: string) => (t ? String(t).replace('T', ' ').slice(0, 19) : '—')
const fmtCost = (ms: number) => (ms == null ? '-' : ms >= 1000 ? (ms / 1000).toFixed(2) + ' s' : ms + ' ms')
const logTagType = (s: string) => (s === 'success' ? 'success' : s === 'failed' ? 'danger' : 'warning')
const logStatusText = (s: string) => (s === 'success' ? '成功' : s === 'failed' ? '失败' : '执行中')

onMounted(() => { loadStats(); loadList(); loadScriptOptions() })
</script>

<style scoped>
.task-page { display: flex; flex-direction: column; gap: 14px; }
.stat-row { display: grid; grid-template-columns: repeat(5, 1fr); gap: 14px; }
.stat-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; border-radius: 14px;
  background: rgba(255,255,255,.72); border: 1px solid rgba(47,123,255,.12); backdrop-filter: blur(10px); }
.stat-ic { width: 44px; height: 44px; border-radius: 12px; display: flex; align-items: center; justify-content: center;
  color: #fff; font-size: 22px; flex-shrink: 0; }
.stat-val { font-size: 24px; font-weight: 700; color: #0f172a; line-height: 1.1; }
.stat-label { font-size: 12.5px; color: #64748b; margin-top: 3px; }
.bar-card, .table-card { border-radius: 14px; border: 1px solid rgba(47,123,255,.12); }
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.spacer { flex: 1; }
.t-name { font-weight: 600; color: #1e293b; }
.t-sub { font-size: 12px; color: #94a3b8; margin-top: 2px; }
.t-time { font-size: 12px; color: #475569; line-height: 1.5; }
.t-time.muted { color: #94a3b8; }
.ok { color: #16a34a; font-weight: 600; }
.bad { color: #dc2626; font-weight: 600; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.detail-block { margin-top: 14px; }
.detail-label { font-weight: 600; color: #334155; margin-bottom: 6px; }
.detail-label.bad { color: #dc2626; }
.detail-pre { background: #0f172a; color: #dbeafe; border-radius: 10px; padding: 12px; font-size: 12.5px;
  max-height: 260px; overflow: auto; white-space: pre-wrap; word-break: break-all; margin: 0; }
.detail-pre.err { background: #2a1215; color: #fecaca; }
</style>
