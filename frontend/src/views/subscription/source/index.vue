<template>
  <div class="sub-page">
    <!-- 统计卡 -->
    <el-row :gutter="14" class="stat-row">
      <el-col :span="6">
        <div class="stat-card stat-blue">
          <el-icon class="stat-icon"><Share /></el-icon>
          <div><div class="stat-label">数据源</div><div class="stat-value">{{ stats.sourceTotal ?? 0 }}</div></div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-violet">
          <el-icon class="stat-icon"><Promotion /></el-icon>
          <div><div class="stat-label">订阅总数</div><div class="stat-value">{{ stats.subTotal ?? 0 }}</div></div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-cyan">
          <el-icon class="stat-icon"><CircleCheck /></el-icon>
          <div><div class="stat-label">正常 / 异常中止</div><div class="stat-value">{{ stats.normalCount ?? 0 }} / {{ stats.abnormalCount ?? 0 }}</div></div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-amber">
          <el-icon class="stat-icon"><DataLine /></el-icon>
          <div><div class="stat-label" title="今日推送数 / 累计成功·失败数">今日推送 / 累计成败</div><div class="stat-value">{{ stats.todayPush ?? 0 }} / {{ stats.successTotal ?? 0 }}·{{ stats.failTotal ?? 0 }}</div></div>
        </div>
      </el-col>
    </el-row>

    <el-card shadow="never" class="main-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="数据源名称 / 描述" clearable style="width:220px" @keyup.enter="loadList" />
        <el-select v-model="query.nodeId" placeholder="全部节点" clearable filterable style="width:180px">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetQuery">重置</el-button>
        <div class="toolbar-spacer" />
        <el-button :icon="Document" @click="openLogs({})">推送审计</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建数据源</el-button>
      </div>

      <el-table :data="list" v-loading="loading" stripe size="default" class="sub-table">
        <el-table-column label="数据源名称" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <el-icon class="sub-icon"><Share /></el-icon>
            <span class="sub-name">{{ row.name }}</span>
            <el-tag v-if="row.oldId" size="small" type="warning" effect="plain" class="legacy-tag">旧库 #{{ row.oldId }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="绑定表单" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ formName(row.formId) || (row.formId ? '#' + row.formId : '未绑定') }}</template>
        </el-table-column>
        <el-table-column label="字段数" width="80" align="center">
          <template #default="{ row }">{{ fieldCount(row.fieldList) }}</template>
        </el-table-column>
        <el-table-column label="节点" width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ nodeName(row.nodeId) }}</template>
        </el-table-column>
        <el-table-column label="描述" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '-' }}</template>
        </el-table-column>
        <el-table-column label="来源" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.source === 'legacy' ? 'warning' : 'success'" effect="plain">
              {{ row.source === 'legacy' ? '旧库迁移' : '手工' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ row.createTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="250">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openSubDrawer(row)">订阅管理</el-button>
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination background layout="total, sizes, prev, pager, next" :total="total"
          v-model:current-page="query.pageNum" v-model:page-size="query.pageSize"
          :page-sizes="[10, 20, 50]" @current-change="loadList" @size-change="loadList" />
      </div>
    </el-card>

    <!-- 新建 / 编辑数据源 -->
    <el-dialog v-model="srcDlg.visible" :title="srcDlg.isEdit ? '编辑数据源' : '新建数据源'" width="720px" @closed="onSrcDlgClosed">
      <el-form :model="srcDlg.form" label-width="96px">
        <el-form-item label="数据源名称" required>
          <el-input v-model="srcDlg.form.name" placeholder="如: 文章发布数据订阅源" maxlength="100" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="所属节点">
              <el-select v-model="srcDlg.form.nodeId" placeholder="选择节点(选表单后自动带出)" clearable filterable style="width:100%">
                <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="绑定表单" required>
              <el-select v-model="srcDlg.form.formId" placeholder="选择表单定义" filterable clearable style="width:100%" @change="onFormChange">
                <el-option v-for="f in forms" :key="f.id" :label="`${f.formName} (${f.formCode})`" :value="f.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="表单字段">
          <div class="field-preview">
            <el-tag v-for="f in srcDlg.fields" :key="f.field" size="small" class="field-tag" type="info" effect="plain">
              {{ f.title || f.field }} <span class="field-code">{{ f.field }}</span>
            </el-tag>
            <span v-if="!srcDlg.fields.length" class="muted">选择表单后自动解析字段(对齐旧 fieldList)</span>
          </div>
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="srcDlg.form.description" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="srcDlg.visible = false">取消</el-button>
        <el-button type="primary" :loading="srcDlg.saving" @click="saveSource">保存</el-button>
      </template>
    </el-dialog>

    <!-- 订阅管理抽屉 -->
    <el-drawer v-model="subDrawer.visible" :title="`订阅管理 - ${subDrawer.source?.name || ''}`" size="76%" destroy-on-close>
      <div class="drawer-toolbar">
        <el-button type="primary" :icon="Plus" @click="openSubCreate">新建订阅</el-button>
        <el-button :icon="Document" @click="openLogs({ sourceId: subDrawer.source?.id })">本源推送审计</el-button>
        <div class="toolbar-spacer" />
        <el-button :icon="Refresh" @click="loadSubs">刷新</el-button>
      </div>
      <el-table :data="subDrawer.list" v-loading="subDrawer.loading" stripe size="small">
        <el-table-column label="订阅名称" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="sub-name">{{ row.name }}</span>
            <el-tag v-if="row.oldId" size="small" type="warning" effect="plain" class="legacy-tag">旧#{{ row.oldId }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="回调地址" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="url-text">{{ row.callBackUrl || (row.dynIds ? 'dyn:// 动态前端' : '-') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="方法" width="70" align="center">
          <template #default="{ row }"><el-tag size="small" effect="plain">{{ (row.method || 'post').toUpperCase() }}</el-tag></template>
        </el-table-column>
        <el-table-column label="状态" width="118">
          <template #default="{ row }">
            <el-select v-model="row.status" size="small" style="width:104px" @change="(v: number) => changeStatus(row, v)">
              <el-option v-for="s in STATUS_OPTS" :key="s.v" :label="s.label" :value="s.v" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="推送统计" width="150">
          <template #default="{ row }">
            <span class="stat-line">总 {{ row.totalCount ?? 0 }} · 成 <b class="ok">{{ row.successCount ?? 0 }}</b> · 败 <b class="err">{{ row.failCount ?? 0 }}</b></span>
            <div class="muted small">{{ row.lastPushTime ? fmtTime(row.lastPushTime) : '未推送' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="最后错误" min-width="150" show-overflow-tooltip>
          <template #default="{ row }"><span class="err-text">{{ row.lastError || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="238">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openSubEdit(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="openTest(row)">测试</el-button>
            <el-button link type="primary" size="small" @click="openReplay(row)">回放</el-button>
            <el-button link type="primary" size="small" @click="openLogs({ subscriptionId: row.id })">日志</el-button>
            <el-button link type="danger" size="small" @click="onSubDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 新建 / 编辑订阅 -->
    <el-dialog v-model="subDlg.visible" :title="subDlg.isEdit ? '编辑订阅' : '新建订阅'" width="780px" @closed="onSubDlgClosed">
      <el-form :model="subDlg.form" label-width="96px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="订阅名称" required>
              <el-input v-model="subDlg.form.name" placeholder="如: 文章发布回调" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="回调方法">
              <el-radio-group v-model="subDlg.form.method">
                <el-radio value="post">POST</el-radio>
                <el-radio value="get">GET</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="回调地址" required>
          <el-input v-model="subDlg.form.callBackUrl" placeholder="http(s):// 接收端地址; dyn:// 动态前端将在阶段10接入" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="8">
            <el-form-item label="初始状态">
              <el-select v-model="subDlg.form.status" style="width:100%">
                <el-option v-for="s in STATUS_OPTS" :key="s.v" :label="s.label" :value="s.v" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="重试次数">
              <el-input-number v-model="subDlg.form.retryCount" :min="1" :max="10" controls-position="right" style="width:100%" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="动态前端ID">
              <el-input v-model="subDlg.form.dynIds" placeholder="逗号分隔(阶段10)" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="推送字段">
          <el-select v-model="subDlg.selectedFields" multiple filterable collapse-tags collapse-tags-tooltip
            placeholder="留空 = 推送全部字段; 可从数据源字段中选择" style="width:100%">
            <el-option v-for="f in subDlg.fieldOptions" :key="f.field" :label="`${f.title || f.field} (${f.field})`" :value="f.field" />
          </el-select>
        </el-form-item>
        <el-form-item label="订阅脚本">
          <el-input v-model="subDlg.form.scriptContent" type="textarea" :rows="9"
            placeholder="可选。脚本接收 params(表单记录), 返回 JSON: {&quot;push&quot;:true,&quot;fields&quot;:[&quot;id&quot;,&quot;title&quot;]}; 不写脚本则按推送字段/全字段推送。"
            class="script-input" />
          <div class="muted small">脚本异常会将订阅置为「脚本错误」, 连续失败达阈值自动中止; 脚本返回 push=false 时本次不推送。</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="subDlg.visible = false">取消</el-button>
        <el-button type="primary" :loading="subDlg.saving" @click="saveSub">保存订阅</el-button>
      </template>
    </el-dialog>

    <!-- 测试推送 -->
    <el-dialog v-model="testDlg.visible" title="手动测试推送" width="680px">
      <el-form label-width="96px">
        <el-form-item label="记录ID">
          <el-input v-model="testDlg.recordId" placeholder="可选: 表单数据主键(form_data.id), 留空用模拟数据" />
        </el-form-item>
        <el-form-item label="模拟数据JSON">
          <el-input v-model="testDlg.mockText" type="textarea" :rows="4" placeholder='可选: {"title":"测试标题","content":"..."}' />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="testDlg.loading" @click="runTest">立即推送</el-button>
          <span class="muted small">测试不改变订阅正式状态, 但会写入推送审计日志。</span>
        </el-form-item>
        <el-form-item v-if="testDlg.result" label="推送结果">
          <div class="test-result">
            <el-alert :title="testDlg.result.success ? '推送成功' : '推送失败'"
              :type="testDlg.result.success ? 'success' : 'error'" :closable="false" show-icon />
            <div class="result-grid">
              <span>HTTP 状态: <b>{{ testDlg.result.statusCode ?? '-' }}</b></span>
              <span>耗时: <b>{{ testDlg.result.costMs ?? '-' }} ms</b></span>
            </div>
            <pre v-if="testDlg.result.responseBody" class="result-pre">{{ testDlg.result.responseBody }}</pre>
            <pre v-if="testDlg.result.errorMessage" class="result-pre err">{{ testDlg.result.errorMessage }}</pre>
          </div>
        </el-form-item>
      </el-form>
    </el-dialog>

    <!-- 数据回放 -->
    <el-dialog v-model="replayDlg.visible" title="历史数据回放" width="620px">
      <el-form label-width="110px">
        <el-form-item label="起始记录ID">
          <el-input v-model="replayDlg.startId" placeholder="可选: 雪花ID区间起点, 留空从头开始" />
        </el-form-item>
        <el-form-item label="结束记录ID">
          <el-input v-model="replayDlg.endId" placeholder="可选: 雪花ID区间终点, 留空到最新" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="replayDlg.starting" @click="startReplay">启动回放</el-button>
          <span class="muted small">按表单记录 id 升序每批 100 条重推, 回放不回写订阅状态。</span>
        </el-form-item>
        <el-form-item v-if="replayDlg.progress" label="回放进度">
          <div class="replay-box">
            <el-tag :type="replayStatusType(replayDlg.progress.status)" size="small">{{ replayStatusText(replayDlg.progress.status) }}</el-tag>
            <div class="result-grid">
              <span>总数 <b>{{ replayDlg.progress.total ?? 0 }}</b></span>
              <span>已处理 <b>{{ replayDlg.progress.processed ?? 0 }}</b></span>
              <span>成功 <b class="ok">{{ replayDlg.progress.success ?? 0 }}</b></span>
              <span>失败 <b class="err">{{ replayDlg.progress.fail ?? 0 }}</b></span>
              <span>最后ID <b>{{ replayDlg.progress.lastId ?? '-' }}</b></span>
            </div>
            <div v-if="replayDlg.progress.error" class="err-text">{{ replayDlg.progress.error }}</div>
          </div>
        </el-form-item>
      </el-form>
    </el-dialog>

    <!-- 推送审计抽屉 -->
    <el-drawer v-model="logDrawer.visible" title="推送审计日志" size="78%" destroy-on-close>
      <div class="drawer-toolbar">
        <el-select v-model="logDrawer.query.status" placeholder="全部结果" clearable style="width:140px" @change="loadLogs">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="推送失败" value="FAIL" />
          <el-option label="脚本错误" value="SCRIPT_ERROR" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadLogs">查询</el-button>
        <div class="toolbar-spacer" />
        <el-button :icon="Refresh" @click="loadLogs">刷新</el-button>
      </div>
      <el-table :data="logDrawer.list" v-loading="logDrawer.loading" stripe size="small">
        <el-table-column label="时间" width="160">
          <template #default="{ row }">{{ row.createTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="触发" width="80" align="center">
          <template #default="{ row }"><el-tag size="small" effect="plain">{{ triggerText(row.triggerType) }}</el-tag></template>
        </el-table-column>
        <el-table-column label="方法" width="70" align="center">
          <template #default="{ row }">{{ (row.requestMethod || '-').toUpperCase() }}</template>
        </el-table-column>
        <el-table-column label="URL" min-width="180" show-overflow-tooltip>
          <template #default="{ row }"><span class="url-text">{{ row.requestUrl }}</span></template>
        </el-table-column>
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'SUCCESS' ? 'success' : 'danger'">{{ logStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="HTTP" width="70" align="center">
          <template #default="{ row }">{{ row.responseStatus ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="80" align="center">
          <template #default="{ row }">{{ row.costMs ?? '-' }}ms</template>
        </el-table-column>
        <el-table-column label="记录ID" width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.recordId || '-' }}</template>
        </el-table-column>
        <el-table-column label="错误/响应" min-width="180" show-overflow-tooltip>
          <template #default="{ row }"><span class="err-text">{{ row.errorMessage || row.responseBody || '-' }}</span></template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, sizes, prev, pager, next" :total="logDrawer.total"
          v-model:current-page="logDrawer.query.pageNum" v-model:page-size="logDrawer.query.pageSize"
          :page-sizes="[10, 20, 50]" @current-change="loadLogs" @size-change="loadLogs" />
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus, Share, Promotion, CircleCheck, DataLine, Document, Refresh } from '@element-plus/icons-vue'
import { nodeList } from '@/api/system'
import request from '@/utils/request'
import {
  subSourcePageApi, subSourceStatsApi, subSourceCreateApi, subSourceUpdateApi, subSourceDeleteApi,
  subFormFieldsApi, subBySourceApi, subCreateApi, subUpdateApi, subDeleteApi, subStatusApi,
  subTestPushApi, subReplayApi, subReplayStatusApi, subPushLogPageApi
} from '@/api/subscription'

const STATUS_OPTS = [
  { v: 0, label: '正常', type: 'success' },
  { v: 1, label: '待审核', type: 'warning' },
  { v: 2, label: '已停止', type: 'info' },
  { v: 3, label: '脚本错误', type: 'warning' },
  { v: 4, label: '推送错误', type: 'danger' },
  { v: 5, label: '错误中止', type: 'danger' }
]

const nodes = ref<any[]>([])
const forms = ref<any[]>([])
const stats = ref<any>({})
const list = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: '' as any })

const nodeLabel = (n: any) => `${n.nodeCode || ''} ${n.nodeName || ''}`.trim()
const nodeName = (id: any) => {
  if (!id) return '-'
  const n = nodes.value.find((x) => String(x.id) === String(id))
  return n ? (n.nodeCode || n.nodeName || String(id)) : String(id)
}
const formName = (id: any) => {
  if (!id) return ''
  const f = forms.value.find((x) => String(x.id) === String(id))
  return f ? f.formName : ''
}
const fieldCount = (fieldList: string) => {
  if (!fieldList) return 0
  try { const arr = JSON.parse(fieldList); return Array.isArray(arr) ? arr.length : 0 } catch { return 0 }
}
const fmtTime = (t: string) => (t ? String(t).replace('T', ' ').slice(0, 19) : '-')
const triggerText = (t: string) => ({ AUTO: '自动', MANUAL: '手动', TEST: '测试', REPLAY: '回放' } as any)[t] || t
const logStatusText = (s: string) => ({ SUCCESS: '成功', FAIL: '失败', SCRIPT_ERROR: '脚本错误' } as any)[s] || s
const replayStatusText = (s: string) => ({ RUNNING: '回放中', DONE: '已完成', ERROR: '异常', NOT_FOUND: '不存在' } as any)[s] || s
const replayStatusType = (s: string) => ({ RUNNING: 'warning', DONE: 'success', ERROR: 'danger', NOT_FOUND: 'info' } as any)[s] || 'info'

async function loadNodes() {
  try { const res = await nodeList(); nodes.value = res.data || [] } catch { nodes.value = [] }
}
async function loadForms() {
  try {
    const res = await request.get('/forms/page', { params: { pageNum: 1, pageSize: 200 } })
    forms.value = res.data?.records || []
  } catch { forms.value = [] }
}
async function loadStats() {
  const res = await subSourceStatsApi(); stats.value = res.data || {}
}
async function loadList() {
  loading.value = true
  try {
    const res = await subSourcePageApi({
      pageNum: query.pageNum, pageSize: query.pageSize,
      keyword: query.keyword || undefined, nodeId: query.nodeId || undefined
    })
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally { loading.value = false }
}
function resetQuery() { query.keyword = ''; query.nodeId = ''; query.pageNum = 1; loadList() }

// ---------- 数据源编辑 ----------
const srcDlg = reactive({ visible: false, isEdit: false, saving: false, form: {} as any, fields: [] as any[] })
function openCreate() {
  srcDlg.isEdit = false; srcDlg.form = { name: '', nodeId: '', formId: '', description: '' }; srcDlg.fields = []
  srcDlg.visible = true
}
function openEdit(row: any) {
  srcDlg.isEdit = true
  srcDlg.form = { id: row.id, name: row.name, nodeId: row.nodeId, formId: row.formId, description: row.description }
  try { srcDlg.fields = row.fieldList ? JSON.parse(row.fieldList) : [] } catch { srcDlg.fields = [] }
  srcDlg.visible = true
}
async function onFormChange(formId: any) {
  srcDlg.fields = []
  if (!formId) return
  const f = forms.value.find((x) => String(x.id) === String(formId))
  if (f && f.nodeId && !srcDlg.form.nodeId) srcDlg.form.nodeId = f.nodeId
  try {
    const res = await subFormFieldsApi(formId)
    srcDlg.fields = res.data || []
  } catch { srcDlg.fields = [] }
}
async function saveSource() {
  if (!srcDlg.form.name?.trim()) { ElMessage.warning('请填写数据源名称'); return }
  if (!srcDlg.form.formId) { ElMessage.warning('请选择绑定表单'); return }
  srcDlg.saving = true
  try {
    const payload = {
      ...srcDlg.form,
      fieldList: JSON.stringify(srcDlg.fields || [])
    }
    if (srcDlg.isEdit) { await subSourceUpdateApi(srcDlg.form.id, payload); ElMessage.success('数据源已更新') }
    else { await subSourceCreateApi(payload); ElMessage.success('数据源已创建') }
    srcDlg.visible = false; loadList(); loadStats()
  } finally { srcDlg.saving = false }
}
function onSrcDlgClosed() { srcDlg.fields = [] }
async function onDelete(row: any) {
  await ElMessageBox.confirm(`确定删除数据源「${row.name}」吗？其下全部订阅将一并逻辑删除。`, '删除确认', { type: 'warning' })
  await subSourceDeleteApi(row.id); ElMessage.success('已删除'); loadList(); loadStats()
}

// ---------- 订阅抽屉 ----------
const subDrawer = reactive({ visible: false, loading: false, source: null as any, list: [] as any[] })
async function openSubDrawer(row: any) {
  subDrawer.source = row; subDrawer.visible = true; await loadSubs()
}
async function loadSubs() {
  if (!subDrawer.source) return
  subDrawer.loading = true
  try {
    const res = await subBySourceApi(subDrawer.source.id)
    subDrawer.list = res.data || []
  } finally { subDrawer.loading = false }
}
async function changeStatus(row: any, v: number) {
  try { await subStatusApi(row.id, v); ElMessage.success('状态已更新'); loadSubs(); loadStats() }
  catch { loadSubs() }
}
async function onSubDelete(row: any) {
  await ElMessageBox.confirm(`确定删除订阅「${row.name}」吗？`, '删除确认', { type: 'warning' })
  await subDeleteApi(row.id); ElMessage.success('已删除'); loadSubs(); loadStats()
}

// ---------- 订阅编辑 ----------
const subDlg = reactive({
  visible: false, isEdit: false, saving: false,
  form: {} as any, selectedFields: [] as string[], fieldOptions: [] as any[]
})
const DEFAULT_SCRIPT = `// 订阅过滤脚本(可选)
// params 为表单记录字段; 返回 JSON 决定是否推送与推送字段
// push: true/false; fields: 要推送的字段名数组
JSON.stringify({ push: true, fields: ["id", "title"] });`

function openSubCreate() {
  subDlg.isEdit = false
  subDlg.form = { sourceId: subDrawer.source.id, name: '', callBackUrl: '', method: 'post', status: 1, retryCount: 3, dynIds: '', scriptContent: DEFAULT_SCRIPT }
  subDlg.selectedFields = []
  loadSubFieldOptions()
  subDlg.visible = true
}
function openSubEdit(row: any) {
  subDlg.isEdit = true
  subDlg.form = {
    id: row.id, sourceId: row.sourceId, name: row.name, callBackUrl: row.callBackUrl,
    method: row.method || 'post', status: row.status, retryCount: row.retryCount ?? 3,
    dynIds: row.dynIds || '', scriptContent: row.scriptContent || ''
  }
  try { subDlg.selectedFields = row.fieldList ? JSON.parse(row.fieldList) : [] } catch { subDlg.selectedFields = [] }
  loadSubFieldOptions()
  subDlg.visible = true
}
function loadSubFieldOptions() {
  try {
    const src = list.value.find((s) => String(s.id) === String(subDrawer.source?.id)) || subDrawer.source
    subDlg.fieldOptions = src?.fieldList ? JSON.parse(src.fieldList) : []
  } catch { subDlg.fieldOptions = [] }
}
async function saveSub() {
  if (!subDlg.form.name?.trim()) { ElMessage.warning('请填写订阅名称'); return }
  if (!subDlg.form.callBackUrl?.trim() && !subDlg.form.dynIds?.trim()) { ElMessage.warning('请填写回调地址或动态前端ID'); return }
  subDlg.saving = true
  try {
    const payload = { ...subDlg.form, fieldList: JSON.stringify(subDlg.selectedFields || []) }
    if (subDlg.isEdit) { await subUpdateApi(subDlg.form.id, payload); ElMessage.success('订阅已更新') }
    else { await subCreateApi(payload); ElMessage.success('订阅已创建') }
    subDlg.visible = false; loadSubs(); loadStats()
  } finally { subDlg.saving = false }
}
function onSubDlgClosed() { subDlg.selectedFields = []; subDlg.fieldOptions = [] }

// ---------- 测试推送 ----------
const testDlg = reactive({ visible: false, loading: false, subId: '' as any, recordId: '', mockText: '', result: null as any })
function openTest(row: any) {
  testDlg.subId = row.id; testDlg.recordId = ''; testDlg.mockText = ''; testDlg.result = null; testDlg.visible = true
}
async function runTest() {
  let mockData: any = null
  if (testDlg.mockText?.trim()) {
    try { mockData = JSON.parse(testDlg.mockText) } catch { ElMessage.error('模拟数据不是合法 JSON'); return }
  }
  testDlg.loading = true; testDlg.result = null
  try {
    const res = await subTestPushApi(testDlg.subId, { recordId: testDlg.recordId || undefined, mockData })
    testDlg.result = res.data || {}
    if (testDlg.result.success) ElMessage.success('推送成功')
    else ElMessage.error('推送失败, 详见结果')
  } finally { testDlg.loading = false }
}

// ---------- 数据回放 ----------
const replayDlg = reactive({ visible: false, starting: false, subId: '' as any, startId: '', endId: '', progress: null as any })
let replayTimer: any = null
function openReplay(row: any) {
  replayDlg.subId = row.id; replayDlg.startId = ''; replayDlg.endId = ''; replayDlg.progress = null; replayDlg.visible = true
}
async function startReplay() {
  replayDlg.starting = true
  try {
    const res = await subReplayApi(replayDlg.subId, { startId: replayDlg.startId || undefined, endId: replayDlg.endId || undefined })
    const replayId = res.data?.replayId
    ElMessage.success('回放已启动')
    replayDlg.progress = { status: 'RUNNING', total: 0, processed: 0, success: 0, fail: 0 }
    stopReplayTimer()
    replayTimer = setInterval(async () => {
      const r = await subReplayStatusApi(replayId)
      replayDlg.progress = r.data
      if (['DONE', 'ERROR', 'NOT_FOUND'].includes(r.data?.status)) stopReplayTimer()
    }, 2000)
  } finally { replayDlg.starting = false }
}
function stopReplayTimer() { if (replayTimer) { clearInterval(replayTimer); replayTimer = null } }

// ---------- 推送审计 ----------
const logDrawer = reactive({
  visible: false, loading: false, list: [] as any[], total: 0,
  query: { pageNum: 1, pageSize: 10, subscriptionId: '' as any, sourceId: '' as any, status: '' }
})
function openLogs(scope: any) {
  logDrawer.query.subscriptionId = scope.subscriptionId || ''
  logDrawer.query.sourceId = scope.sourceId || ''
  logDrawer.query.status = ''; logDrawer.query.pageNum = 1
  logDrawer.visible = true; loadLogs()
}
async function loadLogs() {
  logDrawer.loading = true
  try {
    const res = await subPushLogPageApi({
      pageNum: logDrawer.query.pageNum, pageSize: logDrawer.query.pageSize,
      subscriptionId: logDrawer.query.subscriptionId || undefined,
      sourceId: logDrawer.query.sourceId || undefined,
      status: logDrawer.query.status || undefined
    })
    logDrawer.list = res.data?.records || []
    logDrawer.total = Number(res.data?.total || 0)
  } finally { logDrawer.loading = false }
}

onMounted(() => { loadNodes(); loadForms(); loadStats(); loadList() })
onBeforeUnmount(stopReplayTimer)
</script>

<style scoped>
.sub-page { padding: 4px; }
.stat-row { margin-bottom: 14px; }
.stat-card { display: flex; align-items: center; gap: 14px; padding: 18px 20px; border-radius: 14px; color: #fff; box-shadow: 0 8px 24px rgba(31, 45, 80, .10); height: 100%; box-sizing: border-box; }
.stat-card > div { flex: 1; min-width: 0; }
/* 覆盖全局 main.scss 中 .stat-icon 的 absolute 右上装饰定位, 本页改为左图标 flex 布局, 避免长标题与图标重叠 (licx 2026-12) */
.stat-card .stat-icon { position: static; flex: 0 0 auto; font-size: 34px; opacity: .9; }
.stat-label { font-size: 13px; opacity: .92; line-height: 1.35; }
.stat-value { font-size: 24px; font-weight: 700; margin-top: 2px; white-space: nowrap; }
.stat-blue { background: linear-gradient(135deg, #3b82f6, #2f6bff); }
.stat-violet { background: linear-gradient(135deg, #8b5cf6, #6d44e0); }
.stat-cyan { background: linear-gradient(135deg, #06b6d4, #0891b2); }
.stat-amber { background: linear-gradient(135deg, #f59e0b, #ea7a0c); }
.main-card { border-radius: 14px; border: none; box-shadow: 0 6px 22px rgba(31, 45, 80, .07); }
.toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 14px; flex-wrap: wrap; }
.toolbar-spacer { flex: 1; }
.sub-table .sub-icon { color: #2f7bff; margin-right: 6px; vertical-align: -2px; }
.sub-name { font-weight: 600; color: #1e293b; }
.legacy-tag { margin-left: 8px; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.field-preview { display: flex; flex-wrap: wrap; gap: 8px; }
.field-tag { margin: 0; }
.field-code { color: #94a3b8; font-size: 11px; margin-left: 4px; }
.muted { color: #94a3b8; }
.small { font-size: 12px; }
.drawer-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; }
.url-text { color: #475569; font-size: 12px; word-break: break-all; }
.stat-line { font-size: 12px; color: #475569; }
.ok { color: #16a34a; }
.err { color: #dc2626; }
.err-text { color: #dc2626; font-size: 12px; }
.script-input :deep(textarea) { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12.5px; }
.test-result { width: 100%; }
.result-grid { display: flex; gap: 18px; margin: 10px 0; font-size: 13px; color: #334155; flex-wrap: wrap; }
.result-pre { background: #0f172a; color: #d1e3ff; padding: 10px 12px; border-radius: 8px; font-size: 12px; max-height: 200px; overflow: auto; white-space: pre-wrap; word-break: break-all; }
.result-pre.err { background: #3b1212; color: #fecaca; }
.replay-box { width: 100%; }
</style>
