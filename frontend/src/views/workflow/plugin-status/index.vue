<template>
  <div class="page-card ps-page">
    <!-- 查询模式切换: 分页管理 / 按实例 / 节点+表单+业务键反查(对齐旧 queryPluginStatus) -->
    <el-radio-group v-model="queryMode" class="mode-switch" @change="onModeChange">
      <el-radio-button value="page">分页管理</el-radio-button>
      <el-radio-button value="instance">按流程实例</el-radio-button>
      <el-radio-button value="resolve">节点/表单/业务键反查</el-radio-button>
    </el-radio-group>

    <!-- 分页管理筛选 -->
    <div v-if="queryMode === 'page'" class="toolbar">
      <el-input v-model="query.processInstanceId" placeholder="流程实例ID" clearable style="width:230px" @keyup.enter="loadPage" />
      <el-input v-model="query.nodeId" placeholder="节点ID" clearable style="width:150px" @keyup.enter="loadPage" />
      <el-select v-model="query.status" placeholder="状态" clearable style="width:130px">
        <el-option v-for="(m,k) in statusMap" :key="k" :label="m.label" :value="Number(k)" />
      </el-select>
      <el-input v-model="query.pluginCode" placeholder="插件类型" clearable style="width:170px" @keyup.enter="loadPage" />
      <el-button type="primary" :icon="Search" @click="loadPage">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="success" :icon="VideoPlay" @click="openTest">脚本条件试跑</el-button>
    </div>

    <!-- 按实例查询 -->
    <div v-else-if="queryMode === 'instance'" class="toolbar">
      <el-input v-model="instanceId" placeholder="输入 Flowable 流程实例ID" clearable style="width:360px" @keyup.enter="loadByInstance" />
      <el-button type="primary" :icon="Search" @click="loadByInstance">查询插件状态</el-button>
      <div class="spacer" />
      <el-button type="success" :icon="VideoPlay" @click="openTest">脚本条件试跑</el-button>
    </div>

    <!-- 节点+表单+业务键反查(旧 WorkflowStatusAction.queryPluginStatus 形态) -->
    <div v-else class="toolbar resolve-bar">
      <el-input v-model="resolveForm.nodeId" placeholder="节点ID(如 2133218849516236802)" clearable style="width:240px" />
      <el-input v-model="resolveForm.formId" placeholder="表单ID(可选)" clearable style="width:180px" />
      <el-input v-model="resolveForm.articleId" placeholder="业务键/文章ID(articleId)" clearable style="width:220px" @keyup.enter="loadResolve" />
      <el-button type="primary" :icon="Search" @click="loadResolve">反查插件状态</el-button>
      <div class="spacer" />
      <el-button type="success" :icon="VideoPlay" @click="openTest">脚本条件试跑</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe row-key="id">
      <el-table-column type="expand">
        <template #default="{ row }">
          <div class="expand-box">
            <div><b>插件定义/脚本：</b>{{ row.pluginDefId }}<span v-if="row.scriptCodes">（{{ row.scriptCodes }}）</span></div>
            <div><b>流程定义ID：</b>{{ row.processDefId || '—' }}</div>
            <div><b>业务键：</b>{{ row.businessKey || '—' }}</div>
            <div><b>错误信息：</b><span class="err-text">{{ row.errorMessage || '—' }}</span></div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="104" align="center">
        <template #default="{ row }">
          <el-tag :type="(statusMap[row.status]?.type) || 'info'" size="small">{{ statusMap[row.status]?.label || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="processInstanceId" label="流程实例ID" min-width="180" show-overflow-tooltip />
      <el-table-column prop="nodeId" label="节点ID" width="150" show-overflow-tooltip>
        <template #default="{ row }">{{ row.nodeId || '—' }}</template>
      </el-table-column>
      <el-table-column prop="activityId" label="活动节点" width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ row.activityId || '—' }}</template>
      </el-table-column>
      <el-table-column prop="pluginCode" label="插件类型" width="150" show-overflow-tooltip />
      <el-table-column label="返回值" width="130" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.resultValue != null" class="result-val">{{ row.resultValue }}</span>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column prop="costMs" label="耗时(ms)" width="96" align="right">
        <template #default="{ row }">{{ row.costMs ?? '—' }}</template>
      </el-table-column>
      <el-table-column prop="pluginStartTime" label="开始时间" width="170" />
      <el-table-column prop="pluginEndTime" label="结束时间" width="170">
        <template #default="{ row }">{{ row.pluginEndTime || '—' }}</template>
      </el-table-column>
    </el-table>

    <div v-if="queryMode === 'page'" class="pagination">
      <el-pagination v-model:current-page="query.pageNum" v-model:page-size="query.pageSize" :total="total"
        :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
        @size-change="loadPage" @current-change="loadPage" />
    </div>

    <!-- 脚本条件试跑对话框 -->
    <el-dialog v-model="testVisible" title="脚本条件试跑（阶段14d）" width="620px">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom:14px"
        title="对齐旧 ConditionScriptPlugin(flag 布尔) / SwitchConditionScriptPlugin(__condition__ 字符串)：脚本最后 return 结果；也兼容旧写法 dataPool.flag / dataPool.__condition__。试跑会写一条插件状态审计。" />
      <el-form label-width="96px">
        <el-form-item label="脚本编码">
          <el-input v-model="testForm.scriptCode" placeholder="如 wf.smoke.cond；或 inline:JS源码" />
        </el-form-item>
        <el-form-item label="条件模式">
          <el-radio-group v-model="testForm.mode">
            <el-radio value="CONDITION">CONDITION（布尔分支）</el-radio>
            <el-radio value="SWITCH">SWITCH（字符串分支）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="入参 JSON">
          <el-input v-model="testForm.paramsJson" type="textarea" :rows="4" placeholder='{"amount":2000,"level":"VIP"}' />
        </el-form-item>
      </el-form>
      <div v-if="testResult" class="test-result">
        <div class="tr-head">
          <el-tag :type="testResult.status === 3 ? 'success' : 'danger'" size="small">
            {{ testResult.status === 3 ? '执行成功' : '执行异常' }}
          </el-tag>
          <span v-if="testResult.resultValue != null">返回值：<b>{{ testResult.resultValue }}</b></span>
          <span class="tr-cost">耗时 {{ testResult.costMs }} ms</span>
        </div>
        <div v-if="testResult.stdoutText" class="tr-block"><b>控制台：</b><pre>{{ testResult.stdoutText }}</pre></div>
        <div v-if="testResult.errorMessage" class="tr-block err-text"><b>错误：</b>{{ testResult.errorMessage }}</div>
      </div>
      <template #footer>
        <el-button @click="testVisible = false">关闭</el-button>
        <el-button type="primary" :loading="testLoading" @click="runTest">执行试跑</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, Refresh, VideoPlay } from '@element-plus/icons-vue'
import { wfPluginStatusPage, wfPluginStatusByInstance, wfPluginStatusResolve, wfPluginStatusTestRun } from '@/api/workflowPlugin'

// 插件运行状态(阶段14d) 开发者: licx 2026-12
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const queryMode = ref<'page' | 'instance' | 'resolve'>('page')
const query = reactive({ pageNum: 1, pageSize: 10, processInstanceId: '', nodeId: '', status: undefined as number | undefined, pluginCode: '' })
const instanceId = ref('')
const resolveForm = reactive({ nodeId: '', formId: '', articleId: '' })

const statusMap: Record<number, { label: string; type: string }> = {
  1: { label: '运行中', type: 'info' },
  2: { label: '异常', type: 'danger' },
  3: { label: '正常终止', type: 'success' },
  4: { label: '挂起', type: 'warning' }
}

const loadPage = async () => {
  loading.value = true
  try {
    const res = await wfPluginStatusPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      processInstanceId: query.processInstanceId || undefined,
      nodeId: query.nodeId || undefined,
      status: query.status,
      pluginCode: query.pluginCode || undefined
    })
    list.value = res.data.records || []
    total.value = Number(res.data.total || 0)
  } finally { loading.value = false }
}
const resetQuery = () => {
  query.processInstanceId = ''; query.nodeId = ''; query.status = undefined; query.pluginCode = ''
  query.pageNum = 1; loadPage()
}
const onModeChange = () => { list.value = []; total.value = 0 }

const loadByInstance = async () => {
  if (!instanceId.value.trim()) { ElMessage.warning('请输入流程实例ID'); return }
  loading.value = true
  try {
    const res = await wfPluginStatusByInstance(instanceId.value.trim())
    list.value = res.data || []
    total.value = list.value.length
    if (!list.value.length) ElMessage.info('该实例暂无插件状态记录')
  } finally { loading.value = false }
}

const loadResolve = async () => {
  if (!resolveForm.nodeId && !resolveForm.formId && !resolveForm.articleId) {
    ElMessage.warning('请至少填写节点ID / 表单ID / 业务键之一'); return
  }
  loading.value = true
  try {
    const res = await wfPluginStatusResolve({
      nodeId: resolveForm.nodeId || undefined,
      formId: resolveForm.formId || undefined,
      articleId: resolveForm.articleId || undefined
    })
    list.value = res.data || []
    total.value = list.value.length
    if (!list.value.length) ElMessage.info('未反查到插件状态(旧系统按 nodeId+formId+articleId 定位流程实例)')
  } finally { loading.value = false }
}

// 试跑
const testVisible = ref(false)
const testLoading = ref(false)
const testForm = reactive({ scriptCode: '', mode: 'CONDITION' as 'CONDITION' | 'SWITCH', paramsJson: '{\n  "amount": 2000,\n  "level": "VIP"\n}' })
const testResult = ref<any>(null)
const openTest = () => { testResult.value = null; testVisible.value = true }
const runTest = async () => {
  if (!testForm.scriptCode.trim()) { ElMessage.warning('请输入脚本编码或 inline: 源码'); return }
  let params: Record<string, unknown> = {}
  if (testForm.paramsJson.trim()) {
    try { params = JSON.parse(testForm.paramsJson) } catch { ElMessage.error('入参 JSON 格式非法'); return }
  }
  testLoading.value = true
  try {
    const res = await wfPluginStatusTestRun({ scriptCode: testForm.scriptCode.trim(), mode: testForm.mode, params })
    testResult.value = res.data
    ElMessage.success('试跑完成')
    if (queryMode.value === 'page') loadPage()
  } finally { testLoading.value = false }
}

onMounted(loadPage)
</script>

<style scoped>
.mode-switch { margin-bottom: 14px; }
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 14px; }
.spacer { flex: 1; }
.pagination { display: flex; justify-content: flex-end; margin-top: 14px; }
.expand-box { padding: 8px 18px; line-height: 1.9; font-size: 13px; color: #475569; background: #f8fafc; }
.err-text { color: #dc2626; word-break: break-all; }
.result-val { font-weight: 700; color: #2563eb; }
.test-result { border: 1px solid #e2e8f0; border-radius: 10px; padding: 12px 14px; background: #f8fafc; }
.tr-head { display: flex; align-items: center; gap: 14px; margin-bottom: 8px; font-size: 13px; }
.tr-cost { margin-left: auto; color: #94a3b8; font-size: 12px; }
.tr-block { font-size: 13px; margin-top: 6px; }
.tr-block pre { margin: 4px 0 0; white-space: pre-wrap; word-break: break-all; background: #0f172a; color: #e2e8f0; border-radius: 8px; padding: 8px 10px; font-size: 12px; }
</style>
