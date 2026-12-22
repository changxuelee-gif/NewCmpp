<template>
  <div class="openapi-page">
    <!-- 统计卡 -->
    <el-row :gutter="14" class="stat-row">
      <el-col :span="6">
        <div class="stat-card stat-blue">
          <el-icon class="stat-icon"><Connection /></el-icon>
          <div><div class="stat-label">接口总数</div><div class="stat-value">{{ stats.total ?? 0 }}</div></div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-violet">
          <el-icon class="stat-icon"><Lock /></el-icon>
          <div><div class="stat-label">需登录调用</div><div class="stat-value">{{ stats.reqLoginCount ?? 0 }}</div></div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-cyan">
          <el-icon class="stat-icon"><CircleCheck /></el-icon>
          <div><div class="stat-label">启用中 / 覆盖节点</div><div class="stat-value">{{ stats.enabledCount ?? 0 }} / {{ stats.nodeCount ?? 0 }}</div></div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-amber">
          <el-icon class="stat-icon"><DataLine /></el-icon>
          <div><div class="stat-label">累计调用 / 今日</div><div class="stat-value">{{ stats.totalCalls ?? 0 }} / {{ stats.todayCalls ?? 0 }}</div></div>
        </div>
      </el-col>
    </el-row>

    <el-card shadow="never" class="main-card">
      <!-- 筛选工具栏 -->
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="接口名称 / 说明 / 创建人" clearable style="width:240px" @keyup.enter="loadList" />
        <el-select v-model="query.nodeId" placeholder="全部节点" clearable style="width:170px">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
        <el-select v-model="query.reqLogin" placeholder="登录要求" clearable style="width:130px">
          <el-option label="匿名可调用" :value="0" />
          <el-option label="需登录" :value="1" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态" clearable style="width:110px">
          <el-option label="启用" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetQuery">重置</el-button>
        <div class="toolbar-spacer" />
        <el-button type="primary" :icon="Plus" @click="openCreate">新建接口</el-button>
      </div>

      <el-table :data="list" v-loading="loading" stripe size="default" class="if-table">
        <el-table-column label="接口名称" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">
            <el-icon class="if-icon"><Connection /></el-icon>
            <span class="if-name">{{ row.name }}</span>
            <el-tag v-if="row.oldId" size="small" type="warning" effect="plain" class="legacy-tag">旧库 #{{ row.oldId }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="节点" width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ nodeName(row.nodeId) }}</template>
        </el-table-column>
        <el-table-column label="创建人" width="100" show-overflow-tooltip>
          <template #default="{ row }">{{ row.creator || '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ row.createTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="登录" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.reqLogin === 1 ? 'danger' : 'success'" size="small" effect="plain">
              {{ row.reqLogin === 1 ? '需登录' : '匿名' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="(v: boolean) => toggleStatus(row, v)" />
          </template>
        </el-table-column>
        <el-table-column label="调用次数" width="90" align="center">
          <template #default="{ row }">{{ row.callCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="操作" width="236">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="openScript(row)">脚本/模板</el-button>
            <el-button link type="primary" size="small" @click="openLogs(row)">调用日志</el-button>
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

    <!-- 新建 / 编辑接口 -->
    <el-dialog v-model="editDlg.visible" :title="editDlg.isEdit ? '编辑开放接口' : '新建开放接口'" width="680px">
      <el-form :model="editDlg.form" label-width="92px">
        <el-form-item label="接口名称" required>
          <el-input v-model="editDlg.form.name" placeholder="如: 大模型改稿操作接口" maxlength="100" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="所属节点">
              <el-select v-model="editDlg.form.nodeId" placeholder="选择节点" clearable style="width:100%">
                <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="创建人">
              <el-input v-model="editDlg.form.creator" placeholder="创建人" maxlength="64" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="登录要求">
              <el-radio-group v-model="editDlg.form.reqLogin">
                <el-radio :value="0">匿名可调用</el-radio>
                <el-radio :value="1">需登录</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-switch v-model="editDlg.form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="签名鉴权">
              <el-switch v-model="editDlg.form.signRequired" :active-value="1" :inactive-value="0"
                active-text="强制 HMAC 签名" inactive-text="不校验(旧默认)" />
              <span class="field-hint">开启后调用方须持有效 AppKey 签名</span>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="字段适配器">
              <el-select v-model="editDlg.form.adapterId" placeholder="不绑定（原样返回）" clearable filterable style="width:100%">
                <el-option v-for="a in adapters" :key="a.id"
                  :label="`${a.adapterCode} · ${a.adapterName}（${nodeName(a.nodeId)}）`" :value="a.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="接口说明">
          <el-input v-model="editDlg.form.description" type="textarea" :rows="2" maxlength="1000" show-word-limit />
        </el-form-item>
        <el-form-item label="参数描述">
          <el-input v-model="editDlg.form.paramsJson" type="textarea" :rows="4"
            placeholder='JSON 数组, 如 [{"param1_name":"ac","param1_type":"string","param1_desc":"动作"}]' />
          <el-button size="small" class="json-btn" @click="formatParams">格式化/校验 JSON</el-button>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDlg.visible = false">取消</el-button>
        <el-button type="primary" :loading="editDlg.saving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 脚本 / 模板编辑抽屉 -->
    <el-drawer v-model="scriptDlg.visible" :title="`脚本与输出模板 - ${scriptDlg.name}`" size="72%" destroy-on-close>
      <div class="runtime-urls">
        <div class="url-row"><span class="url-label">新运行时:</span>
          <code>{{ scriptDlg.runtimeUrl }}</code>
          <el-button size="small" @click="copyText(scriptDlg.runtimeUrl)">复制</el-button>
          <el-button size="small" @click="openRuntime(scriptDlg.runtimeUrl)">打开测试</el-button>
        </div>
        <div class="url-row"><span class="url-label">旧版兼容:</span>
          <code>{{ scriptDlg.legacyUrl || '（迁移接口有旧ID时可用）' }}</code>
          <el-button v-if="scriptDlg.legacyUrl" size="small" @click="copyText(scriptDlg.legacyUrl)">复制</el-button>
        </div>
      </div>
      <el-tabs v-model="scriptDlg.activeTab" class="script-tabs">
        <el-tab-pane label="接口脚本 (JS / Rhino 沙箱)" name="script">
          <el-input v-model="scriptDlg.scriptContent" type="textarea" :rows="22" spellcheck="false"
            class="code-area" placeholder="脚本中可通过 params 读取请求参数, return 字符串作为脚本结果; 沙箱内置 db/json/date/string/util/log 插件" />
          <div class="tab-actions">
            <el-button type="primary" :loading="scriptDlg.savingScript" @click="saveScript">保存脚本</el-button>
            <span class="tip">脚本执行结果将作为模板模型 scriptResult; 无模板时以 JSON 返回。</span>
          </div>
        </el-tab-pane>
        <el-tab-pane label="输出模板 (FreeMarker)" name="template">
          <el-input v-model="scriptDlg.templateContent" type="textarea" :rows="22" spellcheck="false"
            class="code-area" placeholder="FreeMarker 模板, 可用 ${params.xxx}、${scriptResult}、${env.ip}、${interface.name} 等" />
          <div class="tab-actions">
            <el-button type="primary" :loading="scriptDlg.savingTemplate" @click="saveTemplate">保存模板</el-button>
            <span class="tip">配置模板后运行时以 text/html 渲染输出; 留空则返回 JSON。</span>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-drawer>

    <!-- 调用日志抽屉 -->
    <el-drawer v-model="logDlg.visible" :title="`调用审计日志 - ${logDlg.interfaceName}`" size="78%" destroy-on-close>
      <div class="log-filter">
        <el-select v-model="logDlg.status" placeholder="全部状态" clearable style="width:130px" @change="loadLogs">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="失败" value="FAIL" />
        </el-select>
        <el-button type="primary" size="small" @click="loadLogs">刷新</el-button>
      </div>
      <el-table :data="logDlg.list" v-loading="logDlg.loading" size="small" class="log-table">
        <el-table-column label="时间" width="160"><template #default="{ row }">{{ row.createTime }}</template></el-table-column>
        <el-table-column label="IP" width="130" show-overflow-tooltip><template #default="{ row }">{{ row.callerIp }}</template></el-table-column>
        <el-table-column label="方法" width="70"><template #default="{ row }">{{ row.requestMethod }}</template></el-table-column>
        <el-table-column label="URI" min-width="200" show-overflow-tooltip><template #default="{ row }">{{ row.requestUri }}</template></el-table-column>
        <el-table-column label="状态码" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.responseStatus === 200 ? 'success' : 'danger'" size="small">{{ row.responseStatus }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="90" align="center"><template #default="{ row }">{{ row.costMs }} ms</template></el-table-column>
        <el-table-column label="结果" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 'SUCCESS' ? 'success' : 'danger'" size="small" effect="plain">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="调用方" width="110" show-overflow-tooltip><template #default="{ row }">{{ row.callerName || '匿名' }}</template></el-table-column>
        <el-table-column label="错误" min-width="180" show-overflow-tooltip><template #default="{ row }">{{ row.errorMessage || '-' }}</template></el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, prev, pager, next" :total="logDlg.total"
          v-model:current-page="logDlg.pageNum" :page-size="logDlg.pageSize" @current-change="loadLogs" />
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus, Connection, Lock, CircleCheck, DataLine } from '@element-plus/icons-vue'
import { nodeList } from '@/api/system'
import {
  openInterfacePageApi, openInterfaceStatsApi, openInterfaceDetailApi,
  openInterfaceCreateApi, openInterfaceUpdateApi, openInterfaceDeleteApi,
  openScriptSaveApi, openTemplateSaveApi, openCallLogPageApi,
  openRuntimeUrl, openLegacyRuntimeUrl, fieldAdapterPageApi, type OpenInterface, type OpenApiCallLog
} from '@/api/openapi'

const loading = ref(false)
const list = ref<OpenInterface[]>([])
const total = ref(0)
const stats = ref<Record<string, number>>({})
const nodes = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: null as any, reqLogin: null as any, status: null as any })

const nodeLabel = (n: any) => `${n.nodeCode || ''} ${n.nodeName || ''}`.trim()
const nodeName = (id: any) => {
  if (!id) return '-'
  const n = nodes.value.find((x) => String(x.id) === String(id))
  return n ? (n.nodeCode || n.nodeName || String(id)) : String(id)
}

const loadNodes = async () => {
  try {
    const res: any = await nodeList()
    nodes.value = res.data || []
  } catch { /* 节点下拉失败不阻塞 */ }
}
const adapters = ref<any[]>([])
const loadAdapters = async () => {
  try {
    const res: any = await fieldAdapterPageApi({ pageNum: 1, pageSize: 500 })
    adapters.value = (res.data?.records || []).filter((a: any) => a.status === 1)
  } catch { /* 适配器下拉失败不阻塞 */ }
}
const loadStats = async () => {
  try {
    const res: any = await openInterfaceStatsApi()
    stats.value = res.data || {}
  } catch { /* 统计失败不阻塞 */ }
}
const loadList = async () => {
  loading.value = true
  try {
    const res: any = await openInterfacePageApi({
      pageNum: query.pageNum, pageSize: query.pageSize, keyword: query.keyword || undefined,
      nodeId: query.nodeId || undefined, reqLogin: query.reqLogin ?? undefined, status: query.status ?? undefined
    })
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  query.keyword = ''; query.nodeId = null; query.reqLogin = null; query.status = null; query.pageNum = 1
  loadList()
}

// ---------- 新建 / 编辑 ----------
const editDlg = reactive({
  visible: false, isEdit: false, saving: false,
  form: { id: null as any, name: '', nodeId: null as any, creator: '', reqLogin: 0, status: 1, signRequired: 0, adapterId: null as any, description: '', paramsJson: '' }
})
const openCreate = () => {
  editDlg.isEdit = false
  editDlg.form = { id: null, name: '', nodeId: null, creator: '', reqLogin: 0, status: 1, signRequired: 0, adapterId: null, description: '', paramsJson: '' }
  editDlg.visible = true
}
const openEdit = async (row: OpenInterface) => {
  const res: any = await openInterfaceDetailApi(row.id!)
  const d = res.data || {}
  editDlg.isEdit = true
  editDlg.form = {
    id: d.id, name: d.name || '', nodeId: d.nodeId ?? null, creator: d.creator || '',
    reqLogin: d.reqLogin ?? 0, status: d.status ?? 1, signRequired: d.signRequired ?? 0, adapterId: d.adapterId ?? null, description: d.description || '', paramsJson: d.paramsJson || ''
  }
  editDlg.visible = true
}
const formatParams = () => {
  const txt = editDlg.form.paramsJson
  if (!txt || !txt.trim()) { ElMessage.info('参数描述为空'); return }
  try {
    editDlg.form.paramsJson = JSON.stringify(JSON.parse(txt), null, 2)
    ElMessage.success('JSON 格式正确')
  } catch (e: any) {
    ElMessage.error('JSON 解析失败: ' + e.message)
  }
}
const saveEdit = async () => {
  if (!editDlg.form.name?.trim()) { ElMessage.warning('请填写接口名称'); return }
  editDlg.saving = true
  try {
    // adapterId 清空时前端传 0, 后端归一化为 null(解绑); 新建未选同样传 0
    const payload = { ...editDlg.form, adapterId: editDlg.form.adapterId ?? 0 }
    if (editDlg.isEdit) {
      await openInterfaceUpdateApi(editDlg.form.id, payload)
      ElMessage.success('接口已更新')
    } else {
      await openInterfaceCreateApi(payload)
      ElMessage.success('接口已创建')
    }
    editDlg.visible = false
    loadList(); loadStats()
  } finally {
    editDlg.saving = false
  }
}

const toggleStatus = async (row: OpenInterface, v: boolean) => {
  try {
    await openInterfaceUpdateApi(row.id!, { status: v ? 1 : 0 })
    row.status = v ? 1 : 0
    ElMessage.success(v ? '已启用' : '已停用')
    loadStats()
  } catch { /* 失败由拦截器提示 */ }
}

const onDelete = async (row: OpenInterface) => {
  await ElMessageBox.confirm(`确定删除接口「${row.name}」吗？逻辑删除后可在数据库恢复。`, '删除确认', { type: 'warning' })
  await openInterfaceDeleteApi(row.id!)
  ElMessage.success('已删除')
  loadList(); loadStats()
}

// ---------- 脚本 / 模板 ----------
const scriptDlg = reactive({
  visible: false, activeTab: 'script', id: null as any, name: '',
  scriptContent: '', templateContent: '', runtimeUrl: '', legacyUrl: '',
  savingScript: false, savingTemplate: false
})
const openScript = async (row: OpenInterface) => {
  const res: any = await openInterfaceDetailApi(row.id!)
  const d = res.data || {}
  scriptDlg.id = d.id
  scriptDlg.name = d.name || ''
  scriptDlg.scriptContent = d.scriptContent || ''
  scriptDlg.templateContent = d.templateContent || ''
  scriptDlg.runtimeUrl = openRuntimeUrl(d.id)
  scriptDlg.legacyUrl = d.oldId ? openLegacyRuntimeUrl(d.oldId) : ''
  scriptDlg.activeTab = 'script'
  scriptDlg.visible = true
}
const saveScript = async () => {
  scriptDlg.savingScript = true
  try {
    await openScriptSaveApi(scriptDlg.id, scriptDlg.scriptContent)
    ElMessage.success('脚本已保存')
  } finally {
    scriptDlg.savingScript = false
  }
}
const saveTemplate = async () => {
  scriptDlg.savingTemplate = true
  try {
    await openTemplateSaveApi(scriptDlg.id, scriptDlg.templateContent)
    ElMessage.success('模板已保存')
  } finally {
    scriptDlg.savingTemplate = false
  }
}
const copyText = async (txt: string) => {
  try { await navigator.clipboard.writeText(txt); ElMessage.success('已复制') } catch { ElMessage.warning('复制失败, 请手动选择复制') }
}
const openRuntime = (url: string) => window.open(url, '_blank')

// ---------- 调用日志 ----------
const logDlg = reactive({
  visible: false, interfaceName: '', interfaceId: null as any,
  list: [] as OpenApiCallLog[], total: 0, pageNum: 1, pageSize: 10, status: '', loading: false
})
const openLogs = (row: OpenInterface) => {
  logDlg.interfaceId = row.id
  logDlg.interfaceName = row.name || ''
  logDlg.pageNum = 1; logDlg.status = ''
  logDlg.visible = true
  loadLogs()
}
const loadLogs = async () => {
  logDlg.loading = true
  try {
    const res: any = await openCallLogPageApi({
      pageNum: logDlg.pageNum, pageSize: logDlg.pageSize,
      interfaceId: logDlg.interfaceId, status: logDlg.status || undefined
    })
    logDlg.list = res.data?.records || []
    logDlg.total = Number(res.data?.total || 0)
  } finally {
    logDlg.loading = false
  }
}

onMounted(async () => {
  await loadNodes()
  await Promise.all([loadList(), loadStats(), loadAdapters()])
})
</script>

<style scoped>
.openapi-page { padding: 4px; }
.stat-row { margin-bottom: 14px; }
.stat-card { display: flex; align-items: center; gap: 14px; padding: 18px 20px; border-radius: 14px; color: #fff; box-shadow: 0 8px 24px rgba(31,78,160,.12); }
.stat-blue { background: linear-gradient(135deg,#2f7bff 0%,#5b9dff 100%); }
.stat-cyan { background: linear-gradient(135deg,#0ea5b7 0%,#38d0e0 100%); }
.stat-violet { background: linear-gradient(135deg,#7c5cff 0%,#a78bfa 100%); }
.stat-amber { background: linear-gradient(135deg,#f59e0b 0%,#fbbf24 100%); }
.stat-icon { font-size: 34px; opacity: .9; }
.stat-label { font-size: 13px; opacity: .92; }
.stat-value { font-size: 24px; font-weight: 700; line-height: 1.25; margin-top: 2px; }
.main-card { border-radius: 14px; border: 1px solid #e8eef7; }
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; }
.toolbar-spacer { flex: 1; }
.if-table { border-radius: 10px; }
.if-icon { color: #2f7bff; margin-right: 6px; vertical-align: -2px; }
.if-name { color: #1e293b; font-size: 13.5px; font-weight: 600; }
.legacy-tag { margin-left: 6px; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.json-btn { margin-top: 8px; }
.field-hint { margin-left: 10px; color: #909399; font-size: 12px; }
.runtime-urls { background: #f6f9ff; border: 1px solid #e3ecfb; border-radius: 10px; padding: 10px 14px; margin-bottom: 12px; }
.url-row { display: flex; align-items: center; gap: 8px; margin: 4px 0; font-size: 13px; }
.url-label { color: #64748b; width: 84px; flex-shrink: 0; }
.url-row code { background: #fff; border: 1px solid #e3ecfb; border-radius: 6px; padding: 3px 8px; color: #2f7bff; flex: 1; word-break: break-all; }
.script-tabs { margin-top: 4px; }
.code-area :deep(textarea) { font-family: Menlo, Consolas, monospace; font-size: 12.5px; line-height: 1.6; }
.tab-actions { display: flex; align-items: center; gap: 12px; margin-top: 10px; }
.tab-actions .tip { color: #94a3b8; font-size: 12px; }
.log-filter { display: flex; gap: 10px; margin-bottom: 12px; }
.log-table { border-radius: 10px; }
</style>
