<template>
  <div class="page-card">
    <el-tabs v-model="activeTab" @tab-change="loadData">
      <el-tab-pane label="待办任务" name="todo">
        <el-table :data="todoList" v-loading="loading" border stripe>
          <el-table-column prop="taskName" label="审批节点" min-width="140" show-overflow-tooltip />
          <el-table-column prop="processInstanceId" label="流程实例ID" width="168" show-overflow-tooltip />
          <el-table-column prop="businessKey" label="业务键" width="120" show-overflow-tooltip />
          <el-table-column label="候选组/候选人" min-width="150">
            <template #default="{ row }">
              <template v-if="row.candidateGroups?.length">
                <el-tag v-for="g in row.candidateGroups" :key="g" size="small" type="warning" class="cg-tag">{{ g }}</el-tag>
              </template>
              <span v-else-if="row.candidateUsers?.length" class="muted">候选用户 {{ row.candidateUsers.length }} 人</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="办理人" width="110">
            <template #default="{ row }">
              <el-tag v-if="row.assignee" size="small" :type="row.delegationState === 'PENDING' ? 'danger' : 'success'">
                {{ row.assignee }}<span v-if="row.delegationState === 'PENDING'">（委派中）</span>
              </el-tag>
              <el-tag v-else size="small" type="info">候选池</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="会签进度" width="130">
            <template #default="{ row }">
              <template v-if="row.multiInstance">
                <el-progress :percentage="signPercent(row)" :stroke-width="10" :text-inside="true"
                  :format="() => `${row.nrOfCompletedInstances}/${row.nrOfInstances}`" />
              </template>
              <span v-else class="muted">非会签</span>
            </template>
          </el-table-column>
          <el-table-column prop="createTime" label="到达时间" width="150" />
          <el-table-column label="操作" width="250" align="center" class-name="op-col">
            <template #default="{ row }">
              <el-button v-if="row.claimable" link type="warning" size="small" @click="onClaim(row)">认领</el-button>
              <template v-else>
                <el-button link type="primary" size="small" @click="openApprove(row)">审批</el-button>
                <el-button link type="info" size="small" @click="openTarget(row, 'transfer')">转办</el-button>
                <el-button link type="info" size="small" @click="openTarget(row, 'delegate')">委派</el-button>
                <el-button v-if="row.delegationState === 'PENDING'" link type="success" size="small" @click="onResolve(row)">归还</el-button>
              </template>
              <el-button link type="info" size="small" @click="openEvents(row)">事件</el-button>
              <el-button link type="primary" size="small" @click="goInstance(row.processInstanceId)">详情</el-button>
            </template>
          </el-table-column>
          <template #empty><el-empty description="暂无待办任务" /></template>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="已办任务" name="done">
        <el-table :data="doneList" v-loading="loading" border stripe>
          <el-table-column prop="taskName" label="审批节点" min-width="140" show-overflow-tooltip />
          <el-table-column prop="processInstanceId" label="流程实例ID" width="170" show-overflow-tooltip />
          <el-table-column prop="businessKey" label="业务键" width="130" show-overflow-tooltip />
          <el-table-column prop="endTime" label="办理时间" width="150" />
          <el-table-column label="操作" width="100" align="center" class-name="op-col">
            <template #default="{ row }">
              <el-button link type="info" size="small" @click="goInstance(row.processInstanceId)">详情</el-button>
            </template>
          </el-table-column>
          <template #empty><el-empty description="暂无已办任务" /></template>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 审批弹窗 -->
    <el-dialog v-model="approve.visible" title="任务审批" width="520px">
      <el-descriptions :column="1" border size="small" class="mb12">
        <el-descriptions-item label="审批节点">{{ approve.task?.taskName }}</el-descriptions-item>
        <el-descriptions-item label="流程实例">{{ approve.task?.processInstanceId }}</el-descriptions-item>
        <el-descriptions-item label="业务键">{{ approve.task?.businessKey || '—' }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="84px">
        <el-form-item label="审批结果">
          <el-radio-group v-model="approve.form.approved">
            <el-radio :value="true">同意</el-radio>
            <el-radio :value="false">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="审批意见">
          <el-input v-model="approve.form.comment" type="textarea" :rows="3"
            :placeholder="approve.form.approved ? '同意意见(可选)' : '请填写驳回原因'" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="approve.visible = false">取消</el-button>
        <el-button :type="approve.form.approved ? 'success' : 'danger'" :loading="submitting" @click="onSubmit">
          确认{{ approve.form.approved ? '同意' : '驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 转办 / 委派 弹窗 -->
    <el-dialog v-model="target.visible" :title="target.mode === 'transfer' ? '转办任务' : '委派任务'" width="520px">
      <el-alert :title="target.mode === 'transfer'
        ? '转办后任务办理人直接变更为目标用户, 原办理人不再持有该任务。'
        : '委派后任务由被委派人办理, 办理完成需「归还」给委托人, 委托人才可继续审批。'"
        type="info" :closable="false" show-icon class="mb12" />
      <el-form label-width="90px">
        <el-form-item label="目标用户" required>
          <el-select v-model="target.userId" filterable placeholder="选择用户(按姓名/账号搜索)" style="width:100%">
            <el-option v-for="u in userOptions" :key="String(u.id)"
              :label="`${u.cnName || u.cn_name || u.username} (${u.username})`" :value="String(u.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="意见说明">
          <el-input v-model="target.comment" type="textarea" :rows="3" placeholder="可选, 记录转办/委派原因" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="target.visible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onTargetSubmit">确认{{ target.mode === 'transfer' ? '转办' : '委派' }}</el-button>
      </template>
    </el-dialog>

    <!-- 任务事件抽屉 -->
    <el-drawer v-model="events.visible" title="任务事件 / 留痕" size="520px">
      <el-timeline v-if="events.list.length">
        <el-timeline-item v-for="e in events.list" :key="e.id" :timestamp="e.createTime" placement="top"
          :type="eventType(e.eventType)">
          <div class="ev-head">
            <el-tag size="small" :type="eventType(e.eventType)">{{ e.eventType }}</el-tag>
            <span class="ev-user">{{ e.operatorName }}</span>
          </div>
          <div class="ev-detail">{{ e.detail }}</div>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-else description="暂无事件记录" :image-size="70" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  wfTodoEnhanced, wfDoneTasks, wfCompleteTask,
  wfClaimTask, wfUnclaimTask, wfTransferTask, wfDelegateTask, wfResolveTask, wfTaskEvents
} from '@/api/workflow'
import { userPage } from '@/api/system'
import { getUserInfoApi } from '@/api/auth'

// 待办/已办 + 认领/转办/委派/会签/事件 (licx 2026-12 阶段6 增强)
const router = useRouter()
const activeTab = ref('todo')
const loading = ref(false)
const todoList = ref<any[]>([])
const doneList = ref<any[]>([])
const currentUserId = ref('')
const userOptions = ref<any[]>([])

const loadData = async () => {
  loading.value = true
  try {
    if (activeTab.value === 'todo') {
      const res = await wfTodoEnhanced()
      todoList.value = res.data || []
    } else {
      const res = await wfDoneTasks()
      doneList.value = res.data || []
    }
  } finally { loading.value = false }
}

const signPercent = (row: any) => {
  const total = Number(row.nrOfInstances || 0)
  const done = Number(row.nrOfCompletedInstances || 0)
  return total > 0 ? Math.round((done / total) * 100) : 0
}

// ---------- 审批 ----------
const approve = reactive({ visible: false, task: null as any, form: { approved: true, comment: '' } })
const submitting = ref(false)
const openApprove = (row: any) => {
  approve.task = row
  approve.form = { approved: true, comment: '' }
  approve.visible = true
}
const onSubmit = async () => {
  if (!approve.form.approved && !approve.form.comment?.trim()) {
    ElMessage.warning('驳回时请填写审批意见')
    return
  }
  submitting.value = true
  try {
    const res = await wfCompleteTask(approve.task.taskId, {
      approved: approve.form.approved,
      comment: approve.form.comment
    })
    ElMessage.success(res.data?.finished ? '流程已办结' : `已提交, 下一节点: ${res.data?.nextTaskName || ''}`)
    approve.visible = false
    loadData()
  } finally { submitting.value = false }
}

// ---------- 认领 / 取消认领 ----------
const onClaim = async (row: any) => {
  await wfClaimTask(row.taskId)
  ElMessage.success('已认领, 任务进入你的待办')
  loadData()
}

// ---------- 转办 / 委派 ----------
const target = reactive({ visible: false, mode: 'transfer' as 'transfer' | 'delegate', task: null as any, userId: '', comment: '' })
const openTarget = async (row: any, mode: 'transfer' | 'delegate') => {
  target.mode = mode
  target.task = row
  target.userId = ''
  target.comment = ''
  target.visible = true
  if (!userOptions.value.length) {
    try {
      const res = await userPage({ pageNum: 1, pageSize: 200 })
      userOptions.value = res.data?.records || []
    } catch { userOptions.value = [] }
  }
}
const onTargetSubmit = async () => {
  if (!target.userId) { ElMessage.warning('请选择目标用户'); return }
  submitting.value = true
  try {
    if (target.mode === 'transfer') {
      await wfTransferTask(target.task.taskId, { targetUserId: target.userId, comment: target.comment })
      ElMessage.success('已转办')
    } else {
      await wfDelegateTask(target.task.taskId, { targetUserId: target.userId, comment: target.comment })
      ElMessage.success('已委派, 被委派人办理后需归还')
    }
    target.visible = false
    loadData()
  } finally { submitting.value = false }
}

// ---------- 委派归还 ----------
const onResolve = async (row: any) => {
  const { value } = await ElMessageBox.prompt('被委派人已办理, 确认归还到你的待办? 可填写意见', '委派归还', {
    confirmButtonText: '确认归还', cancelButtonText: '取消', inputValue: ''
  })
  await wfResolveTask(row.taskId, { comment: value })
  ElMessage.success('已归还')
  loadData()
}

// ---------- 事件 ----------
const events = reactive({ visible: false, list: [] as any[] })
const openEvents = async (row: any) => {
  const res = await wfTaskEvents({ processInstanceId: row.processInstanceId, taskId: row.taskId })
  events.list = res.data || []
  events.visible = true
}
const eventType = (t: string) => {
  if (['APPROVE', 'CLAIM', 'RESOLVE'].includes(t)) return 'success'
  if (['REJECT', 'TRANSFER', 'DELEGATE', 'UNCLAIM'].includes(t)) return 'warning'
  return 'info'
}

const goInstance = (id: string) => router.push(`/workflow/instance?id=${id}`)

onMounted(async () => {
  loadData()
  try {
    const info = await getUserInfoApi()
    currentUserId.value = String(info.data?.id || info.data?.userId || '')
  } catch { /* 忽略, 后端鉴权兜底 */ }
})
</script>

<style scoped>
.mb12 { margin-bottom: 12px; }
.muted { color: #94a3b8; font-size: 12px; }
.cg-tag { margin-right: 4px; margin-bottom: 2px; }
.ev-head { display: flex; align-items: center; gap: 10px; }
.ev-user { color: #64748b; font-size: 12px; margin-left: auto; }
.ev-detail { margin-top: 6px; font-size: 13px; color: #475569; background: #f8fafc; border-radius: 6px; padding: 6px 10px; }
:deep(.op-col .cell) { padding-left: 4px; padding-right: 4px; white-space: nowrap; }
:deep(.op-col .el-button) { padding: 2px 5px; margin: 0; font-size: 12px; }
</style>
