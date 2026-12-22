<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="流程名称 / Key" clearable style="width:220px" @keyup.enter="loadData" />
      <el-input v-model="query.nodeId" placeholder="所属节点ID(可选, 类租户隔离)" clearable style="width:190px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button :icon="Files" @click="router.push('/workflow/legacy')">旧流程迁移归档</el-button>
      <el-button :icon="Edit" @click="goDesigner()">新建流程</el-button>
      <el-button type="primary" :icon="Promotion" @click="openStart">发起审批</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="processName" label="流程名称" min-width="170" show-overflow-tooltip />
      <el-table-column prop="processKey" label="流程 Key" width="150" show-overflow-tooltip />
      <el-table-column prop="version" label="版本" width="60" align="center" />
      <el-table-column label="来源" width="90" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.source === 'legacy' ? 'warning' : 'primary'">
            {{ row.source === 'legacy' ? '旧系统迁移' : '手工设计' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="候选组" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.candidateGroups" class="muted">{{ row.candidateGroups }}</span>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="会签" width="70" align="center">
        <template #default="{ row }">
          <el-tag v-if="Number(row.multiInstance) === 1" size="small" type="danger">会签</el-tag>
          <span v-else class="muted">否</span>
        </template>
      </el-table-column>
      <el-table-column label="绑定表单" width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.bindFormName">{{ row.bindFormName }}</span>
          <span v-else-if="row.formId">表单 #{{ row.formId }}</span>
          <span v-else class="muted">未绑定</span>
        </template>
      </el-table-column>
      <el-table-column label="所属节点" width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.nodeId" class="node-id">{{ row.nodeId }}</span>
          <span v-else class="muted">未绑定节点</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" align="center" class-name="op-col">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openStart(row)">发起</el-button>
          <el-button link type="warning" size="small" @click="goDesigner(row.processKey)">设计</el-button>
          <el-button link type="info" size="small" @click="openVersions(row)">版本</el-button>
          <el-button link type="primary" size="small" @click="openBind(row)">表单</el-button>
          <el-dropdown trigger="click" @command="(c: string) => onRowCommand(c, row)">
            <el-button link type="info" size="small">更多<el-icon class="el-icon--right"><ArrowDown /></el-icon></el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item :command="row.status === 1 ? 'suspend' : 'activate'">
                  {{ row.status === 1 ? '停用(挂起)' : '启用(激活)' }}
                </el-dropdown-item>
                <el-dropdown-item command="delete" divided>删除流程定义</el-dropdown-item>
                <el-dropdown-item command="todo">前往待办</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination v-model:current-page="query.pageNum" v-model:page-size="query.pageSize" :total="total"
        :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
        @size-change="loadData" @current-change="loadData" />
    </div>

    <!-- 发起审批(支持按流程定义 / 按表单数据) -->
    <el-dialog v-model="start.visible" title="发起审批流程" width="580px">
      <el-radio-group v-model="start.mode" class="mb12">
        <el-radio-button value="def">按流程定义发起</el-radio-button>
        <el-radio-button value="form">按表单数据发起</el-radio-button>
      </el-radio-group>

      <el-form label-width="100px">
        <template v-if="start.mode === 'def'">
          <el-form-item label="选择流程" required>
            <el-select v-model="start.form.processKey" placeholder="选择已部署流程" style="width:100%">
              <el-option v-for="d in definitions" :key="d.processKey" :label="`${d.processName} (v${d.version})`" :value="d.processKey" />
            </el-select>
          </el-form-item>
          <el-form-item label="业务键" required>
            <el-input v-model="start.form.businessKey" placeholder="如表单数据 ID / 内容 ID" />
          </el-form-item>
          <el-form-item label="流程标题">
            <el-input v-model="start.form.title" placeholder="便于在实例列表识别" />
          </el-form-item>
          <el-form-item label="绑定表单ID">
            <el-input v-model="start.form.formId" placeholder="可选, 表单定义 ID" />
          </el-form-item>
        </template>
        <template v-else>
          <el-form-item label="表单数据ID" required>
            <el-input v-model="start.form.formDataId" placeholder="表单数据实例 ID(雪花 ID, 字符串)" />
          </el-form-item>
          <el-form-item label="流程标题">
            <el-input v-model="start.form.title" placeholder="可选, 默认取 流程名-表单数据ID" />
          </el-form-item>
          <el-alert type="info" :closable="false" show-icon
            title="按表单数据发起要求该表单已在流程设计器中绑定一个启用的流程定义, 系统自动以表单数据 ID 作为业务键。" />
        </template>
      </el-form>
      <template #footer>
        <el-button @click="start.visible = false">取消</el-button>
        <el-button type="primary" :loading="starting" @click="onStart">确认发起</el-button>
      </template>
    </el-dialog>

    <!-- 版本历史 + 回滚 -->
    <el-dialog v-model="ver.visible" :title="`版本历史 - ${ver.key}`" width="720px">
      <el-table :data="ver.list" v-loading="ver.loading" border size="small" max-height="420">
        <el-table-column prop="version" label="版本" width="70" align="center">
          <template #default="{ row }">v{{ row.version }}</template>
        </el-table-column>
        <el-table-column prop="name" label="部署名称" min-width="180" show-overflow-tooltip />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.suspensionState === 'ACTIVE' ? 'success' : 'info'" size="small">
              {{ row.suspensionState === 'ACTIVE' ? '激活' : '挂起' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="deploymentTime" label="部署时间" width="170" />
        <el-table-column label="操作" width="110" align="center">
          <template #default="{ row }">
            <el-button link type="warning" size="small" :disabled="row.version === ver.latest"
                        @click="onRollback(row)">回滚到此版</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="ver-tip">回滚会把该版本的 BPMN XML 重新部署为同 Key 的最新版本(Flowable 不支持原地改版本), 历史版本与在途实例不受影响。</div>
      <template #footer>
        <el-button @click="ver.visible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 绑定表单 -->
    <el-dialog v-model="bind.visible" :title="`绑定表单 - ${bind.key}`" width="520px">
      <el-form label-width="90px">
        <el-form-item label="流程名称">
          <el-input :model-value="bind.processName" readonly />
        </el-form-item>
        <el-form-item label="选择表单">
          <el-select v-model="bind.formId" placeholder="选择表单定义(可清空解绑)" clearable filterable style="width:100%">
            <el-option v-for="f in bind.forms" :key="f.id" :label="`${f.formName} (#${f.id})`" :value="String(f.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属节点">
          <el-input v-model="bind.nodeId" placeholder="节点雪花ID(可选, 留空则不修改节点归属)" clearable />
        </el-form-item>
        <el-alert type="info" :closable="false" show-icon class="bind-tip"
          title="节点即旧系统业务租户: 绑定后该流程定义仅在对应节点的设计时/运行时可见; 留空保存仅更新表单绑定。" />
      </el-form>
      <template #footer>
        <el-button @click="bind.visible = false">取消</el-button>
        <el-button type="primary" :loading="bind.saving" @click="onBindSave">保存绑定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Promotion, Edit, Files, ArrowDown } from '@element-plus/icons-vue'
import {
  wfDefinitionPage, wfDefinitionList, wfStartInstance,
  wfDefinitionVersions, wfRollbackVersion, wfBindForm,
  wfSuspendDefinition, wfActivateDefinition, wfDeleteDefinition, wfStartByForm
} from '@/api/workflow'
import { formPage } from '@/api/business'

// 流程定义列表 + 发起 + 生命周期 + 绑定 (licx 2026-12 阶段2/阶段6)
const router = useRouter()
const loading = ref(false)
const list = ref<any[]>([])
const definitions = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: '' })

const loadData = async () => {
  loading.value = true
  try {
    // 阶段14f: 空 nodeId 不下发, 避免空串转 Long 类型转换异常
    const params: Record<string, unknown> = {
      pageNum: query.pageNum, pageSize: query.pageSize,
      keyword: query.keyword?.trim() || undefined,
      nodeId: query.nodeId?.trim() ? query.nodeId.trim() : undefined
    }
    const res = await wfDefinitionPage(params)
    list.value = res.data.records
    total.value = Number(res.data.total)
  } finally { loading.value = false }
}
const resetQuery = () => { query.keyword = ''; query.nodeId = ''; query.pageNum = 1; loadData() }

const start = reactive({
  visible: false, mode: 'def' as 'def' | 'form',
  form: { processKey: '', businessKey: '', title: '', formId: '', formDataId: '' }
})
const starting = ref(false)
const openStart = (row?: any) => {
  start.mode = 'def'
  start.form = {
    processKey: row?.processKey || definitions.value[0]?.processKey || '',
    businessKey: '', title: '',
    formId: row?.formId ? String(row.formId) : '',
    formDataId: ''
  }
  start.visible = true
}
const onStart = async () => {
  starting.value = true
  try {
    if (start.mode === 'form') {
      if (!start.form.formDataId?.trim()) { ElMessage.warning('请填写表单数据ID'); return }
      const res = await wfStartByForm({ formDataId: String(start.form.formDataId).trim(), title: start.form.title || undefined })
      ElMessage.success(`流程已发起, 实例ID: ${res.data}`)
    } else {
      if (!start.form.processKey) { ElMessage.warning('请选择流程'); return }
      if (!start.form.businessKey?.trim()) { ElMessage.warning('请填写业务键'); return }
      const payload: Record<string, unknown> = {
        processKey: start.form.processKey,
        businessKey: start.form.businessKey,
        title: start.form.title || undefined,
        formId: start.form.formId ? String(start.form.formId) : undefined
      }
      const res = await wfStartInstance(payload)
      ElMessage.success(`流程已发起, 实例ID: ${res.data}`)
    }
    start.visible = false
    router.push('/workflow/todo')
  } finally { starting.value = false }
}
const goTodo = () => router.push('/workflow/todo')
const goDesigner = (key?: string) => router.push(key ? `/workflow/designer/${key}` : '/workflow/designer')

// ---------- 行内更多: 启停 / 删除 / 待办 ----------
const onRowCommand = async (cmd: string, row: any) => {
  if (cmd === 'todo') return goTodo()
  if (cmd === 'suspend') {
    await ElMessageBox.confirm(`确认停用(挂起)流程「${row.processName}」? 挂起后新实例无法发起, 在途任务暂不可办理。`, '停用确认', { type: 'warning' })
    await wfSuspendDefinition(row.processKey)
    ElMessage.success('已停用')
    loadData()
  } else if (cmd === 'activate') {
    await wfActivateDefinition(row.processKey)
    ElMessage.success('已启用')
    loadData()
  } else if (cmd === 'delete') {
    const { value } = await ElMessageBox.prompt(
      `确认删除流程定义「${row.processName} v${row.version}」? 输入 DELETE 确认(级联删除部署与历史需谨慎)。`,
      '删除流程定义', { confirmButtonText: '确认删除', cancelButtonText: '取消', inputPlaceholder: '输入 DELETE', inputValidator: (v) => v === 'DELETE' || '请输入 DELETE' })
    if (value !== 'DELETE') return
    await wfDeleteDefinition(row.processDefId, true)
    ElMessage.success('流程定义已删除')
    loadData()
  }
}

// ---------- 版本历史 / 回滚 ----------
const ver = reactive({ visible: false, key: '', latest: 0, loading: false, list: [] as any[] })
const openVersions = async (row: any) => {
  ver.key = row.processKey
  ver.visible = true
  ver.loading = true
  ver.list = []
  try {
    const res = await wfDefinitionVersions(row.processKey)
    ver.list = res.data || []
    ver.latest = ver.list.length ? Number(ver.list[0].version) : 0
  } finally { ver.loading = false }
}
const onRollback = async (row: any) => {
  try {
    await ElMessageBox.confirm(
      `确认将流程「${ver.key}」回滚到 v${row.version}? 系统会把该版本 XML 重新部署为最新版本。`,
      '版本回滚确认', { type: 'warning', confirmButtonText: '确认回滚', cancelButtonText: '取消' })
  } catch { return }
  try {
    const res = await wfRollbackVersion(ver.key, Number(row.version))
    ElMessage.success(`已回滚, 最新版本 v${res.data?.version || ''}`)
    await openVersions({ processKey: ver.key })
    loadData()
  } catch (e: any) {
    ElMessage.error('回滚失败: ' + (e?.message || e))
  }
}

// ---------- 绑定表单 ----------
const bind = reactive({ visible: false, key: '', processName: '', formId: '', nodeId: '', saving: false, forms: [] as any[] })
const openBind = async (row: any) => {
  bind.key = row.processKey
  bind.processName = row.processName || ''
  bind.formId = row.formId ? String(row.formId) : ''
  bind.nodeId = row.nodeId ? String(row.nodeId) : ''
  bind.visible = true
  if (!bind.forms.length) {
    try {
      const res = await formPage({ pageNum: 1, pageSize: 200 })
      bind.forms = res.data?.records || []
    } catch { bind.forms = [] }
  }
}
const onBindSave = async () => {
  bind.saving = true
  try {
    await wfBindForm(bind.key, {
      formId: bind.formId === '' ? null : bind.formId,
      nodeId: bind.nodeId.trim() === '' ? null : bind.nodeId.trim()
    })
    ElMessage.success('表单绑定已保存')
    bind.visible = false
    loadData()
  } catch (e: any) {
    ElMessage.error('绑定失败: ' + (e?.message || e))
  } finally { bind.saving = false }
}

onMounted(async () => {
  loadData()
  const res = await wfDefinitionList()
  definitions.value = res.data || []
})
</script>

<style scoped>
.mb12 { margin-bottom: 12px; }
.muted { color: #94a3b8; font-size: 12px; }
.node-id { font-family: ui-monospace, Menlo, Consolas, monospace; font-size: 12px; color: #475569; }
.bind-tip { margin-top: 4px; }
:deep(.op-col .cell) { padding-left: 4px; padding-right: 4px; white-space: nowrap; }
:deep(.op-col .el-button) { padding: 2px 5px; margin: 0; font-size: 12px; }
.ver-tip { margin-top: 10px; font-size: 12px; color: #94a3b8; line-height: 1.6; }
</style>
