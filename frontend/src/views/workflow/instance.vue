<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="流程名 / 业务键" clearable style="width:220px" @keyup.enter="loadData" />
      <el-input v-model="query.nodeId" placeholder="节点ID(可选, 类租户隔离)" clearable style="width:190px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button :icon="Bell" @click="router.push('/workflow/todo')">前往待办</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="processDefinitionName" label="流程名称" min-width="150" show-overflow-tooltip />
      <el-table-column prop="businessKey" label="业务键" width="120" show-overflow-tooltip />
      <el-table-column prop="title" label="实例标题" min-width="150" show-overflow-tooltip />
      <el-table-column label="状态" width="92" align="center">
        <template #default="{ row }">
          <el-tag :type="stateTagType(row.state)" size="small">{{ stateLabel(row.state) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="currentTaskName" label="当前节点" width="110" show-overflow-tooltip>
        <template #default="{ row }">{{ row.currentTaskName || '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="240" align="center" class-name="op-col">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
          <template v-if="row.state === 'RUNNING'">
            <el-button link type="warning" size="small" @click="onSuspend(row)">挂起</el-button>
            <el-button link type="danger" size="small" @click="onTerminate(row)">终止</el-button>
          </template>
          <template v-else-if="row.state === 'SUSPENDED'">
            <el-button link type="success" size="small" @click="onActivate(row)">恢复</el-button>
            <el-button link type="primary" size="small" @click="openRetry(row)">重试</el-button>
            <el-button link type="danger" size="small" @click="onTerminate(row)">终止</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination v-model:current-page="query.pageNum" v-model:page-size="query.pageSize" :total="total"
        :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
        @size-change="loadData" @current-change="loadData" />
    </div>

    <!-- 实例详情抽屉(含绑定表单 + 审批记录 + 流程事件) -->
    <el-drawer v-model="detail.visible" title="流程实例详情" size="640px">
      <div v-if="detail.data" class="detail-wrap">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="流程名称">{{ detail.data.processDefinitionName }}</el-descriptions-item>
          <el-descriptions-item label="实例ID">{{ detail.data.processInstanceId }}</el-descriptions-item>
          <el-descriptions-item label="业务键">{{ detail.data.businessKey || '—' }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="stateTagType(detail.data.state)" size="small">{{ stateLabel(detail.data.state) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="当前节点">{{ detail.data.currentTaskName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="开始时间">{{ detail.data.startTime }}</el-descriptions-item>
          <el-descriptions-item label="结束时间">{{ detail.data.endTime || '—' }}</el-descriptions-item>
        </el-descriptions>

        <!-- 绑定表单数据(阶段6) -->
        <template v-if="detail.data.formData">
          <div class="timeline-title">绑定表单数据</div>
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="表单名称">{{ detail.data.formData.formName || '—' }}（{{ detail.data.formData.formCode || '—' }}）</el-descriptions-item>
            <el-descriptions-item label="表单数据ID">{{ detail.data.formData.formDataId }}</el-descriptions-item>
            <el-descriptions-item label="数据状态">{{ detail.data.formData.status }}</el-descriptions-item>
          </el-descriptions>
          <pre class="json-pre">{{ prettyJson(detail.data.formData.dataJson) }}</pre>
        </template>

        <div class="timeline-title">审批流转记录</div>
        <el-timeline v-if="detail.data.records?.length">
          <el-timeline-item v-for="r in detail.data.records" :key="r.id"
            :timestamp="r.createTime" :type="actionType(r.action)" placement="top">
            <div class="tl-head">
              <el-tag :type="actionType(r.action)" size="small">{{ actionLabel(r.action) }}</el-tag>
              <span class="tl-node">{{ r.taskName || '流程' }}</span>
              <span class="tl-user">{{ r.approverName }}</span>
            </div>
            <div v-if="r.comment" class="tl-comment">{{ r.comment }}</div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="暂无审批记录" :image-size="70" />

        <!-- 阶段14e: 插件执行记录(联动阶段14d wf_plugin_status) -->
        <div class="timeline-title">插件执行记录</div>
        <el-timeline v-if="pluginRecords.length">
          <el-timeline-item v-for="p in pluginRecords" :key="p.id"
            :timestamp="p.pluginEndTime || p.pluginStartTime" :type="pluginTimelineType(p.status)" placement="top">
            <div class="tl-head">
              <el-tag :type="pluginTagType(p.status)" size="small">{{ pluginStatusLabel(p.status) }}</el-tag>
              <span class="tl-node">{{ p.pluginCode || p.pluginDefId }}</span>
              <span v-if="p.resultValue != null" class="tl-result">返回：{{ p.resultValue }}</span>
              <span class="tl-user">{{ p.costMs != null ? p.costMs + ' ms' : '' }}</span>
            </div>
            <div v-if="p.errorMessage" class="tl-comment err-text">{{ p.errorMessage }}</div>
            <div v-if="p.activityId" class="tl-comment">
              活动节点：{{ p.activityId }}<span v-if="p.nodeId">　节点：{{ p.nodeId }}</span>
            </div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="该实例暂无脚本插件执行记录" :image-size="60" />

        <div class="timeline-title">流程事件留痕</div>
        <el-timeline v-if="events.list.length">
          <el-timeline-item v-for="e in events.list" :key="e.id" :timestamp="e.createTime"
            :type="eventType(e.eventType)" placement="top">
            <div class="tl-head">
              <el-tag :type="eventType(e.eventType)" size="small">{{ e.eventType }}</el-tag>
              <span class="tl-node">{{ e.taskName || '流程' }}</span>
              <span class="tl-user">{{ e.operatorName }}</span>
            </div>
            <div v-if="e.detail" class="tl-comment">{{ e.detail }}</div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="暂无事件" :image-size="60" />
      </div>
    </el-drawer>

    <!-- 阶段14c 实例重试 / 活动回退跳转 -->
    <el-dialog v-model="retryVisible" title="重试流程实例" width="540px">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom:14px"
        title="挂起态将自动恢复；会重试失败作业(DeadLetterJob)。可选填目标 BPMN 活动 ID 进行回退/跳转，留空则仅恢复与重试作业，不代替人工审批。" />
      <el-form label-width="110px">
        <el-form-item label="实例ID">
          <el-input v-model="retryForm.processInstanceId" disabled />
        </el-form-item>
        <el-form-item label="目标活动ID">
          <el-input v-model="retryForm.targetActivityId" placeholder="如 userTask2，留空则不跳转" />
        </el-form-item>
        <el-form-item label="运维意见">
          <el-input v-model="retryForm.comment" type="textarea" :rows="3" placeholder="重试/回退原因(写入审批记录)" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="retryVisible = false">取消</el-button>
        <el-button type="primary" :loading="retryLoading" @click="submitRetry">确认重试</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Bell } from '@element-plus/icons-vue'
import {
  wfInstancePage, wfInstanceDetailWithForm, wfTerminateInstance, wfTaskEvents,
  wfSuspendInstance, wfActivateInstance, wfRetryInstance
} from '@/api/workflow'
import { wfPluginStatusByInstance } from '@/api/workflowPlugin'

// 流程实例监控 + 审批时间线 + 绑定表单 + 事件 (licx 2026-12 阶段2/阶段6)
const route = useRoute()
const router = useRouter()
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: '' })

const loadData = async () => {
  loading.value = true
  try {
    const res = await wfInstancePage(query)
    list.value = res.data.records
    total.value = Number(res.data.total)
  } finally { loading.value = false }
}
const resetQuery = () => { query.keyword = ''; query.nodeId = ''; query.pageNum = 1; loadData() }

const detail = reactive({ visible: false, data: null as any })
const events = reactive({ list: [] as any[] })
// 阶段14e: 实例详情联动阶段14d 插件执行记录时间线
const pluginRecords = ref<any[]>([])
const openDetail = async (row: any) => {
  pluginRecords.value = []
  const [d, ev, pl] = await Promise.all([
    wfInstanceDetailWithForm(row.processInstanceId),
    wfTaskEvents({ processInstanceId: row.processInstanceId }),
    wfPluginStatusByInstance(row.processInstanceId).catch(() => ({ data: [] }))
  ])
  detail.data = d.data
  events.list = ev.data || []
  pluginRecords.value = pl.data || []
  detail.visible = true
}
const onTerminate = async (row: any) => {
  const { value } = await ElMessageBox.prompt('请输入终止原因', '终止流程', {
    confirmButtonText: '确认终止', cancelButtonText: '取消', inputValue: '管理员终止'
  })
  await wfTerminateInstance(row.processInstanceId, value)
  ElMessage.success('流程已终止')
  loadData()
}

// ===== 阶段14c: 实例级挂起 / 恢复 / 重试 =====
const stateLabel = (s: string) => (s === 'RUNNING' ? '审批中' : s === 'SUSPENDED' ? '已挂起' : '已结束')
const stateTagType = (s: string) => (s === 'RUNNING' ? 'warning' : s === 'SUSPENDED' ? 'danger' : 'success')

const onSuspend = async (row: any) => {
  const { value } = await ElMessageBox.prompt('挂起后该实例下任务暂停办理，可随时恢复。请输入挂起原因', '挂起流程实例', {
    confirmButtonText: '确认挂起', cancelButtonText: '取消', inputValue: '管理员挂起', type: 'warning'
  })
  await wfSuspendInstance(row.processInstanceId, value)
  ElMessage.success('流程已挂起')
  loadData()
}
const onActivate = async (row: any) => {
  await ElMessageBox.confirm('确认恢复该挂起实例？恢复后任务可继续办理。', '恢复流程实例', {
    type: 'success', confirmButtonText: '确认恢复', cancelButtonText: '取消'
  })
  await wfActivateInstance(row.processInstanceId, '管理员恢复')
  ElMessage.success('流程已恢复')
  loadData()
}

const retryVisible = ref(false)
const retryLoading = ref(false)
const retryForm = reactive({ processInstanceId: '', targetActivityId: '', comment: '' })
const openRetry = (row: any) => {
  retryForm.processInstanceId = row.processInstanceId
  retryForm.targetActivityId = row.currentTaskDefinitionKey || ''
  retryForm.comment = ''
  retryVisible.value = true
}
const submitRetry = async () => {
  retryLoading.value = true
  try {
    const res: any = await wfRetryInstance(retryForm.processInstanceId, {
      targetActivityId: retryForm.targetActivityId.trim() || undefined,
      comment: retryForm.comment || undefined
    })
    const d = res.data || {}
    ElMessage.success(`重试完成：失败作业 ${d.retriedJobs ?? 0} 个${d.movedTo ? `，已跳转至 ${d.movedTo}` : ''}`)
    retryVisible.value = false
    loadData()
    if (detail.visible && detail.data?.processInstanceId === retryForm.processInstanceId) {
      openDetail({ processInstanceId: retryForm.processInstanceId })
    }
  } finally {
    retryLoading.value = false
  }
}

const actionType = (a: string) =>
  (a === 'APPROVE' || a === 'ACTIVATE' ? 'success'
    : a === 'REJECT' || a === 'TERMINATE' || a === 'SUSPEND' ? 'danger'
    : a === 'RETRY' ? 'primary' : 'info')
const actionLabel = (a: string) => ({
  APPROVE: '同意', REJECT: '驳回', TERMINATE: '终止', SUSPEND: '挂起', ACTIVATE: '恢复', RETRY: '重试',
  CLAIM: '认领', TRANSFER: '转办', DELEGATE: '委派', RESOLVE: '归还'
} as Record<string, string>)[a] || a
const eventType = (t: string) => (['APPROVE', 'CLAIM', 'RESOLVE'].includes(t) ? 'success' : ['REJECT', 'TRANSFER', 'DELEGATE', 'UNCLAIM'].includes(t) ? 'warning' : 'info')
// 阶段14e: 插件执行记录时间线状态映射(对齐阶段14d 1运行/2异常/3终止/4挂起)
const pluginStatusLabel = (s: number) =>
  ({ 1: '运行中', 2: '异常', 3: '正常终止', 4: '挂起' } as Record<number, string>)[s] || `状态${s}`
const pluginTagType = (s: number) => (s === 3 ? 'success' : s === 2 ? 'danger' : s === 4 ? 'warning' : 'info')
const pluginTimelineType = (s: number) => (s === 3 ? 'success' : s === 2 ? 'danger' : s === 4 ? 'warning' : 'primary')
const prettyJson = (raw: any) => {
  if (!raw) return ''
  try { return JSON.stringify(typeof raw === 'string' ? JSON.parse(raw) : raw, null, 2) } catch { return String(raw) }
}

onMounted(async () => {
  await loadData()
  if (route.query.id) {
    pluginRecords.value = []
    const [d, ev, pl] = await Promise.all([
      wfInstanceDetailWithForm(String(route.query.id)),
      wfTaskEvents({ processInstanceId: String(route.query.id) }),
      wfPluginStatusByInstance(String(route.query.id)).catch(() => ({ data: [] }))
    ])
    detail.data = d.data
    events.list = ev.data || []
    pluginRecords.value = pl.data || []
    detail.visible = true
  }
})
</script>

<style scoped>
.timeline-title { font-size: 14px; font-weight: 600; color: #1e293b; margin: 18px 0 14px; }
.tl-head { display: flex; align-items: center; gap: 10px; }
.tl-node { font-weight: 600; color: #1e293b; font-size: 13px; }
.tl-user { color: #94a3b8; font-size: 12px; margin-left: auto; }
.tl-comment { margin-top: 6px; font-size: 13px; color: #475569; background: #f8fafc; border-radius: 6px; padding: 6px 10px; }
.tl-result { font-weight: 700; color: #2563eb; font-size: 12px; }
.err-text { color: #dc2626; word-break: break-all; }
.json-pre { max-height: 220px; overflow: auto; background: #0f172a; color: #e2e8f0; border-radius: 8px; padding: 12px; font-size: 12px; line-height: 1.6; white-space: pre-wrap; word-break: break-all; margin-top: 10px; }
:deep(.op-col .cell) { padding-left: 4px; padding-right: 4px; white-space: nowrap; }
:deep(.op-col .el-button) { padding: 2px 5px; margin: 0; font-size: 12px; }
</style>
