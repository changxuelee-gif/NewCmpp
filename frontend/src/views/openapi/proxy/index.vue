<template>
  <div class="px-page">
    <el-alert type="warning" :closable="false" show-icon class="px-tip">
      <template #title>
        旧 ProxyAction 安全重建（保真 <b>/runtime/proxy.jhtml</b> 等四动作）。旧系统无鉴权/白名单存在 SSRF 风险，
        新系统<b>默认关闭</b>，需显式启用并配置 host 白名单；强制 http/https、内网/环回/云元数据拦截、超时与体积上限、调用审计。
        「允许内网」仅用于本地联调，生产必须关闭。
      </template>
    </el-alert>

    <el-card shadow="never" class="px-card">
      <template #header>
        <div class="px-head">
          <span class="card-title">代理配置</span>
          <div>
            <el-button @click="openAudit">调用审计</el-button>
            <el-button type="primary" @click="openCreate">新建配置</el-button>
          </div>
        </div>
      </template>
      <el-table :data="list" v-loading="loading" border stripe size="small">
        <el-table-column label="节点" width="150">
          <template #default="{ row }">{{ row.nodeId ? nodeName(row.nodeId) : '全局默认' }}</template>
        </el-table-column>
        <el-table-column prop="configName" label="配置名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">{{ row.enabled === 1 ? '启用' : '关闭' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="白名单 Host" min-width="220">
          <template #default="{ row }">
            <el-tag v-for="h in parseHosts(row.allowedHosts).slice(0, 4)" :key="h" size="small" class="host-tag">{{ h }}</el-tag>
            <span v-if="parseHosts(row.allowedHosts).length > 4" class="more">+{{ parseHosts(row.allowedHosts).length - 4 }}</span>
            <span v-if="!parseHosts(row.allowedHosts).length" class="muted">未配置(拒绝所有)</span>
          </template>
        </el-table-column>
        <el-table-column prop="allowedMethods" label="方法" width="120" />
        <el-table-column label="超时/体积" width="150">
          <template #default="{ row }">{{ row.connectTimeoutMs }}/{{ row.readTimeoutMs }}ms · {{ Math.round((row.maxBytes||0)/1024/1024) }}MB</template>
        </el-table-column>
        <el-table-column label="匿名" width="80">
          <template #default="{ row }">
            <el-tag :type="row.allowAnonymous === 1 ? 'warning' : 'info'" size="small">{{ row.allowAnonymous === 1 ? '允许' : '需登录' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openTest(row)">测试</el-button>
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination class="px-pager" layout="total, prev, pager, next" :total="total"
        :page-size="query.pageSize" :current-page="query.pageNum" @current-change="onPage" />
    </el-card>

    <!-- 编辑抽屉 -->
    <el-drawer v-model="editVisible" :title="editForm.id ? '编辑代理配置' : '新建代理配置'" size="520px">
      <el-form :model="editForm" label-width="120px" label-position="right">
        <el-form-item label="节点">
          <el-select v-model="editForm.nodeId" placeholder="全局默认(0)" clearable filterable style="width:100%" :disabled="!!editForm.id">
            <el-option :value="0" label="全局默认（node_id=0）" />
            <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="配置名称"><el-input v-model="editForm.configName" placeholder="如：图片代理白名单" /></el-form-item>
        <el-form-item label="启用代理">
          <el-switch v-model="editForm.enabled" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="关闭" />
        </el-form-item>
        <el-form-item label="Host 白名单">
          <div class="host-editor">
            <div v-for="(h, i) in editForm.hosts" :key="i" class="host-row">
              <el-input v-model="editForm.hosts[i]" placeholder="example.com / .example.com / *.example.com / a.com:8080" />
              <el-button link type="danger" @click="editForm.hosts.splice(i, 1)">删除</el-button>
            </div>
            <el-button size="small" @click="editForm.hosts.push('')">+ 添加 Host</el-button>
            <div class="hint">精确域名、后缀(.example.com)、通配(*.example.com)，可带端口；为空则拒绝所有目标。</div>
          </div>
        </el-form-item>
        <el-form-item label="允许方法">
          <el-select v-model="editForm.methods" multiple style="width:100%">
            <el-option label="GET" value="GET" /><el-option label="POST" value="POST" />
          </el-select>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12"><el-form-item label="连接超时(ms)"><el-input-number v-model="editForm.connectTimeoutMs" :min="1000" :step="500" style="width:100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="读取超时(ms)"><el-input-number v-model="editForm.readTimeoutMs" :min="1000" :step="1000" style="width:100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="响应上限(MB)"><el-input-number v-model="editForm.maxBytesMb" :min="0.1" :step="1" :precision="1" style="width:100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="跟随重定向"><el-switch v-model="editForm.followRedirects" :active-value="1" :inactive-value="0" /></el-form-item></el-col>
        </el-row>
        <el-form-item label="允许内网/环回">
          <el-switch v-model="editForm.allowPrivateNetwork" :active-value="1" :inactive-value="0" />
          <span class="danger-hint">仅本地联调开启，生产必须关闭（防 SSRF）</span>
        </el-form-item>
        <el-form-item label="旧入口允许匿名">
          <el-switch v-model="editForm.allowAnonymous" :active-value="1" :inactive-value="0" />
          <span class="hint">关闭时 /runtime/proxy.jhtml 需登录；旧系统本匿名，此为收紧开关。</span>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="editForm.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-drawer>

    <!-- 在线测试 -->
    <el-dialog v-model="testVisible" title="代理在线测试" width="640px">
      <el-form label-width="80px">
        <el-form-item label="目标 URL"><el-input v-model="testForm.url" placeholder="https://example.com/api" /></el-form-item>
        <el-form-item label="方法">
          <el-radio-group v-model="testForm.method"><el-radio-button value="GET">GET</el-radio-button><el-radio-button value="POST">POST</el-radio-button></el-radio-group>
        </el-form-item>
      </el-form>
      <el-button type="primary" :loading="testing" @click="runTest">发起请求</el-button>
      <div v-if="testResult" class="test-result">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="结果">
            <el-tag :type="testResult.result === 'PASS' ? 'success' : testResult.result === 'BLOCK' ? 'danger' : 'warning'" size="small">{{ testResult.result }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="状态码">{{ testResult.statusCode }}</el-descriptions-item>
          <el-descriptions-item label="耗时">{{ testResult.costMs }}ms</el-descriptions-item>
          <el-descriptions-item label="字节">{{ testResult.bytes }}</el-descriptions-item>
          <el-descriptions-item label="最终 URL" :span="2">{{ testResult.finalUrl }}</el-descriptions-item>
          <el-descriptions-item v-if="testResult.blockedReason" label="原因" :span="2">
            <span class="danger-hint">{{ testResult.blockedReason }}</span>
          </el-descriptions-item>
        </el-descriptions>
        <pre v-if="testResult.bodyPreview" class="json-pre">{{ testResult.bodyPreview }}</pre>
      </div>
    </el-dialog>

    <!-- 审计抽屉 -->
    <el-drawer v-model="auditVisible" title="代理调用审计（最近 100 条）" size="720px">
      <el-table :data="auditList" border stripe size="small" max-height="600">
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column prop="method" label="方法" width="70" />
        <el-table-column prop="host" label="Host" min-width="140" show-overflow-tooltip />
        <el-table-column prop="statusCode" label="状态" width="70" />
        <el-table-column prop="bytes" label="字节" width="90" />
        <el-table-column prop="costMs" label="耗时ms" width="80" />
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="row.result === 'PASS' ? 'success' : row.result === 'BLOCK' ? 'danger' : 'warning'" size="small">{{ row.result }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="clientIp" label="IP" width="120" />
        <el-table-column prop="errorMsg" label="原因" min-width="160" show-overflow-tooltip />
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { nodeList } from '@/api/system'
import {
  proxyConfigPageApi, proxyConfigCreateApi, proxyConfigUpdateApi, proxyConfigDeleteApi,
  proxyConfigTestApi, proxyCallLogsApi
} from '@/api/runtimeCompat'

const nodes = ref<any[]>([])
const list = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ pageNum: 1, pageSize: 10 })

const editVisible = ref(false)
const saving = ref(false)
const editForm = reactive<any>({
  id: null, nodeId: 0, configName: '', enabled: 0, hosts: [], methods: ['GET'],
  connectTimeoutMs: 5000, readTimeoutMs: 10000, maxBytesMb: 2,
  followRedirects: 0, allowPrivateNetwork: 0, allowAnonymous: 0, remark: ''
})

const testVisible = ref(false)
const testing = ref(false)
const testForm = reactive({ id: null as any, url: '', method: 'GET' })
const testResult = ref<any>(null)

const auditVisible = ref(false)
const auditList = ref<any[]>([])

const nodeLabel = (n: any) => `${n.nodeCode || ''} ${n.nodeName || ''}`.trim()
const nodeName = (id: any) => {
  const n = nodes.value.find((x) => String(x.id) === String(id))
  return n ? (n.nodeCode || n.nodeName || String(id)) : String(id)
}
const parseHosts = (json: string) => { try { return JSON.parse(json || '[]') } catch { return [] } }

async function loadNodes() { try { const res: any = await nodeList(); nodes.value = res.data || [] } catch { /* ignore */ } }
async function loadList() {
  loading.value = true
  try {
    const res: any = await proxyConfigPageApi(query)
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally { loading.value = false }
}
function onPage(p: number) { query.pageNum = p; loadList() }

function openCreate() {
  Object.assign(editForm, {
    id: null, nodeId: 0, configName: '', enabled: 0, hosts: [], methods: ['GET'],
    connectTimeoutMs: 5000, readTimeoutMs: 10000, maxBytesMb: 2,
    followRedirects: 0, allowPrivateNetwork: 0, allowAnonymous: 0, remark: ''
  })
  editVisible.value = true
}
function openEdit(row: any) {
  Object.assign(editForm, {
    id: row.id, nodeId: row.nodeId ?? 0, configName: row.configName, enabled: row.enabled,
    hosts: parseHosts(row.allowedHosts), methods: (row.allowedMethods || 'GET').split(',').filter(Boolean),
    connectTimeoutMs: row.connectTimeoutMs, readTimeoutMs: row.readTimeoutMs,
    maxBytesMb: Math.round((row.maxBytes || 2097152) / 1024 / 1024 * 10) / 10,
    followRedirects: row.followRedirects, allowPrivateNetwork: row.allowPrivateNetwork,
    allowAnonymous: row.allowAnonymous, remark: row.remark
  })
  editVisible.value = true
}
async function save() {
  if (!editForm.configName) { ElMessage.warning('请填写配置名称'); return }
  if (editForm.enabled === 1 && !editForm.hosts.some((h: string) => h.trim())) {
    ElMessage.warning('启用前至少配置一个 Host 白名单'); return
  }
  saving.value = true
  try {
    const payload = {
      nodeId: editForm.nodeId ?? 0, configName: editForm.configName, enabled: editForm.enabled,
      allowedHosts: JSON.stringify(editForm.hosts.map((h: string) => h.trim()).filter(Boolean)),
      allowedMethods: editForm.methods.join(','),
      connectTimeoutMs: editForm.connectTimeoutMs, readTimeoutMs: editForm.readTimeoutMs,
      maxBytes: Math.round((editForm.maxBytesMb || 2) * 1024 * 1024),
      followRedirects: editForm.followRedirects, allowPrivateNetwork: editForm.allowPrivateNetwork,
      allowAnonymous: editForm.allowAnonymous, remark: editForm.remark
    }
    if (editForm.id) { await proxyConfigUpdateApi(editForm.id, payload) } else { await proxyConfigCreateApi(payload) }
    ElMessage.success('保存成功')
    editVisible.value = false
    loadList()
  } finally { saving.value = false }
}
async function onDelete(row: any) {
  await ElMessageBox.confirm(`确认删除配置「${row.configName}」？`, '提示', { type: 'warning' })
  await proxyConfigDeleteApi(row.id)
  ElMessage.success('已删除')
  loadList()
}

function openTest(row: any) {
  testForm.id = row.id; testForm.url = ''; testForm.method = 'GET'; testResult.value = null
  testVisible.value = true
}
async function runTest() {
  if (!testForm.url) { ElMessage.warning('请输入目标 URL'); return }
  testing.value = true
  try {
    const res: any = await proxyConfigTestApi(testForm.id, { url: testForm.url, method: testForm.method })
    testResult.value = res.data
  } finally { testing.value = false }
}

async function openAudit() {
  auditVisible.value = true
  try {
    const res: any = await proxyCallLogsApi({ pageNum: 1, pageSize: 100 })
    auditList.value = res.data?.records || []
  } catch { auditList.value = [] }
}

onMounted(() => { loadNodes(); loadList() })
</script>

<style scoped>
.px-page { padding: 16px; }
.px-tip { margin-bottom: 14px; }
.px-card { border-radius: 14px; }
.px-head { display: flex; align-items: center; justify-content: space-between; }
.card-title { font-weight: 600; font-size: 15px; }
.px-pager { margin-top: 14px; justify-content: flex-end; }
.host-tag { margin-right: 6px; margin-bottom: 4px; }
.more { color: #909399; font-size: 12px; }
.muted { color: #c0c4cc; font-size: 12px; }
.host-editor { width: 100%; }
.host-row { display: flex; gap: 8px; margin-bottom: 8px; align-items: center; }
.hint { font-size: 12px; color: #909399; line-height: 1.5; margin-top: 4px; }
.danger-hint { color: #f56c6c; font-size: 12px; margin-left: 8px; }
.test-result { margin-top: 16px; }
.json-pre { background: #0f172a; color: #e2e8f0; padding: 12px; border-radius: 10px; max-height: 260px; overflow: auto; font-size: 12px; margin-top: 12px; white-space: pre-wrap; }
</style>
