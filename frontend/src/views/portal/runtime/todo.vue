<template>
  <!-- 运行时门户-待办审批(业务人员): 复用登录即可的 /workflow/tasks/*, 对齐旧 runtime 审批操作链 (licx 2026-12 阶段9b-6b-2b) -->
  <div class="rt-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><Bell /></el-icon>
          <span>待办审批</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">运行时业务人员审批工作台</el-tag>
        </div>
        <el-button :icon="Refresh" @click="loadData">刷新</el-button>
      </div>

      <el-tabs v-model="activeTab" @tab-change="loadData">
        <el-tab-pane label="待办任务" name="todo">
          <el-table :data="todoList" v-loading="loading" border stripe>
            <el-table-column label="审批节点" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ row.taskName || row.name || '—' }}</template>
            </el-table-column>
            <el-table-column prop="processInstanceId" label="流程实例ID" width="170" show-overflow-tooltip />
            <el-table-column prop="businessKey" label="业务键" width="130" show-overflow-tooltip />
            <el-table-column label="办理人" width="110">
              <template #default="{ row }">
                <el-tag v-if="row.assignee" size="small" type="success">{{ row.assignee }}</el-tag>
                <span v-else class="muted">候选池</span>
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="到达时间" width="160" />
            <el-table-column label="操作" width="120" align="center" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link size="small" @click="openApprove(row)">审批</el-button>
              </template>
            </el-table-column>
            <template #empty><el-empty description="暂无待办任务" /></template>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="已办任务" name="done">
          <el-table :data="doneList" v-loading="loading" border stripe>
            <el-table-column label="审批节点" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ row.taskName || row.name || '—' }}</template>
            </el-table-column>
            <el-table-column prop="processInstanceId" label="流程实例ID" width="170" show-overflow-tooltip />
            <el-table-column prop="businessKey" label="业务键" width="130" show-overflow-tooltip />
            <el-table-column prop="endTime" label="办理时间" width="160" />
            <template #empty><el-empty description="暂无已办任务" /></template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 审批弹窗 -->
    <el-dialog v-model="approve.visible" title="任务审批" width="520px">
      <el-descriptions :column="1" border size="small" class="mb12">
        <el-descriptions-item label="审批节点">{{ approve.task?.taskName || approve.task?.name }}</el-descriptions-item>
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Bell, Refresh } from '@element-plus/icons-vue'
import { wfTodoTasks, wfDoneTasks, wfCompleteTask } from '@/api/workflow'

// 运行时待办: 仅依赖登录即可的任务端点, 不引入设计时转办/委派/用户分页等管理动作
const activeTab = ref<'todo' | 'done'>('todo')
const loading = ref(false)
const todoList = ref<any[]>([])
const doneList = ref<any[]>([])
const submitting = ref(false)

const approve = reactive({ visible: false, task: null as any, form: { approved: true, comment: '' } })

async function loadData() {
  loading.value = true
  try {
    if (activeTab.value === 'todo') {
      const res = await wfTodoTasks()
      todoList.value = res.data || []
    } else {
      const res = await wfDoneTasks()
      doneList.value = res.data || []
    }
  } finally {
    loading.value = false
  }
}

function openApprove(row: any) {
  approve.task = row
  approve.form = { approved: true, comment: '' }
  approve.visible = true
}

async function onSubmit() {
  if (!approve.form.approved && !approve.form.comment?.trim()) {
    ElMessage.warning('驳回时请填写审批意见')
    return
  }
  const taskId = approve.task?.taskId || approve.task?.id
  submitting.value = true
  try {
    const res = await wfCompleteTask(taskId, {
      approved: approve.form.approved,
      comment: approve.form.comment
    })
    ElMessage.success(res.data?.finished ? '流程已办结' : `已提交, 下一节点: ${res.data?.nextTaskName || ''}`)
    approve.visible = false
    loadData()
  } finally {
    submitting.value = false
  }
}

onMounted(loadData)
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.muted { color: #94a3b8; font-size: 12px; }
.mb12 { margin-bottom: 12px; }
</style>
