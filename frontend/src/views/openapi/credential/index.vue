<template>
  <div class="cred-page">
    <el-card shadow="never" class="main-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="AppKey / 应用名称" clearable style="width:230px" @keyup.enter="loadList" />
        <el-select v-model="query.nodeId" placeholder="全部节点" clearable style="width:180px">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态" clearable style="width:110px">
          <el-option label="启用" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetQuery">重置</el-button>
        <div class="toolbar-spacer" />
        <el-button type="primary" :icon="Plus" @click="openCreate">新建凭证</el-button>
      </div>

      <el-alert type="info" :closable="false" show-icon class="tip-bar">
        <template #title>
          签名鉴权为阶段14a 商用安全增强（旧 CMPP 无此机制，默认关闭）。调用方在请求头携带
          <b>X-App-Key / X-Timestamp / X-Nonce / X-Sign</b>，签名串为
          <code>METHOD\nURI\nTIMESTAMP\nNONCE\nSHA256(body)</code> 的 HMAC-SHA256。
        </template>
      </el-alert>

      <el-table :data="list" v-loading="loading" stripe size="default">
        <el-table-column label="AppKey" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="appkey">{{ row.appKey }}</span>
          </template>
        </el-table-column>
        <el-table-column label="应用名称" min-width="150" show-overflow-tooltip prop="appName" />
        <el-table-column label="节点" width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ nodeName(row.nodeId) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="(v: boolean) => toggleStatus(row, v)" />
          </template>
        </el-table-column>
        <el-table-column label="过期时间" width="165">
          <template #default="{ row }">{{ row.expireTime || '永久' }}</template>
        </el-table-column>
        <el-table-column label="授权接口" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" type="info" effect="plain">{{ allowedCount(row.allowedInterfaceIds) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="165">
          <template #default="{ row }">{{ row.createTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openReset(row)">重置密钥</el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination background layout="total, sizes, prev, pager, next" :total="total"
          v-model:current-page="query.pageNum" v-model:page-size="query.pageSize"
          :page-sizes="[10, 20, 50]" @current-change="loadList" @size-change="loadList" />
      </div>
    </el-card>

    <!-- 新建 / 编辑 -->
    <el-dialog v-model="editDlg.visible" :title="editDlg.isEdit ? '编辑凭证' : '新建应用凭证'" width="560px" destroy-on-close>
      <el-form :model="editDlg.form" label-width="100px">
        <el-form-item label="所属节点" required>
          <el-select v-model="editDlg.form.nodeId" placeholder="选择节点" style="width:100%" :disabled="editDlg.isEdit">
            <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="应用名称" required>
          <el-input v-model="editDlg.form.appName" placeholder="如：凤凰FM内容对接" />
        </el-form-item>
        <el-form-item v-if="!editDlg.isEdit" label="有效期(天)">
          <el-input-number v-model="editDlg.form.expireDays" :min="1" :max="3650" :step="30" />
          <span class="form-hint">留空或 0 表示永久有效</span>
        </el-form-item>
        <el-form-item v-else label="过期时间">
          <el-date-picker v-model="editDlg.form.expireTime" type="datetime" placeholder="留空=永久"
            value-format="YYYY-MM-DD HH:mm:ss" style="width:100%" />
        </el-form-item>
        <el-form-item label="授权接口">
          <el-input v-model="editDlg.form.allowedInterfaceIds" type="textarea" :rows="2"
            placeholder="接口 ID 的 JSON 数组，如 [123,456]；留空表示允许全部接口" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="editDlg.form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDlg.visible = false">取消</el-button>
        <el-button type="primary" :loading="editDlg.saving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 明文密钥一次性展示 -->
    <el-dialog v-model="secretDlg.visible" title="凭证密钥（仅显示一次，请立即复制保存）" width="600px" :close-on-click-modal="false">
      <el-alert type="warning" :closable="false" show-icon class="secret-warn"
        title="AppSecret 仅在创建/重置时明文返回，关闭后无法再次查看；库内仅存 AES/GCM 密文。" />
      <div class="secret-row"><span class="secret-label">AppKey</span><code class="secret-val">{{ secretDlg.appKey }}</code></div>
      <div class="secret-row"><span class="secret-label">AppSecret</span><code class="secret-val secret">{{ secretDlg.appSecret }}</code></div>
      <template #footer>
        <el-button @click="copySecret">复制 AppSecret</el-button>
        <el-button type="primary" @click="secretDlg.visible = false">我已保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus } from '@element-plus/icons-vue'
import { nodeList } from '@/api/system'
import {
  appCredentialPageApi, appCredentialCreateApi, appCredentialUpdateApi,
  appCredentialDeleteApi, appCredentialResetSecretApi, appCredentialStatusApi,
  type OpenAppCredential
} from '@/api/openapi'

const loading = ref(false)
const list = ref<OpenAppCredential[]>([])
const total = ref(0)
const nodes = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: null as any, status: null as any })

const nodeLabel = (n: any) => `${n.nodeCode || ''} ${n.nodeName || ''}`.trim()
const nodeName = (id: any) => {
  if (!id) return '-'
  const n = nodes.value.find((x) => String(x.id) === String(id))
  return n ? (n.nodeCode || n.nodeName || String(id)) : String(id)
}
const allowedCount = (json?: string) => {
  if (!json) return '全部'
  try { const a = JSON.parse(json); return Array.isArray(a) && a.length ? `${a.length} 个` : '全部' } catch { return '配置异常' }
}

const loadNodes = async () => {
  try { const res: any = await nodeList(); nodes.value = res.data || [] } catch { /* 不阻塞 */ }
}
const loadList = async () => {
  loading.value = true
  try {
    const res: any = await appCredentialPageApi({
      pageNum: query.pageNum, pageSize: query.pageSize, keyword: query.keyword || undefined,
      nodeId: query.nodeId || undefined, status: query.status ?? undefined
    })
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally { loading.value = false }
}
const resetQuery = () => { query.keyword = ''; query.nodeId = null; query.status = null; query.pageNum = 1; loadList() }

const editDlg = reactive({
  visible: false, isEdit: false, saving: false,
  form: { id: null as any, nodeId: null as any, appName: '', expireDays: 365, expireTime: '', allowedInterfaceIds: '', remark: '' }
})
const openCreate = () => {
  editDlg.isEdit = false
  editDlg.form = { id: null, nodeId: query.nodeId || null, appName: '', expireDays: 365, expireTime: '', allowedInterfaceIds: '', remark: '' }
  editDlg.visible = true
}
const openEdit = (row: OpenAppCredential) => {
  editDlg.isEdit = true
  editDlg.form = {
    id: row.id, nodeId: row.nodeId ?? null, appName: row.appName || '', expireDays: 365,
    expireTime: row.expireTime || '', allowedInterfaceIds: row.allowedInterfaceIds || '', remark: row.remark || ''
  }
  editDlg.visible = true
}
const saveEdit = async () => {
  if (!editDlg.form.nodeId) { ElMessage.warning('请选择所属节点'); return }
  if (!editDlg.form.appName?.trim()) { ElMessage.warning('请填写应用名称'); return }
  editDlg.saving = true
  try {
    if (editDlg.isEdit) {
      await appCredentialUpdateApi(editDlg.form.id, {
        appName: editDlg.form.appName, expireTime: editDlg.form.expireTime || null,
        allowedInterfaceIds: editDlg.form.allowedInterfaceIds || null, remark: editDlg.form.remark
      })
      ElMessage.success('凭证已更新')
      editDlg.visible = false
    } else {
      const res: any = await appCredentialCreateApi({
        nodeId: editDlg.form.nodeId, appName: editDlg.form.appName,
        expireDays: editDlg.form.expireDays || undefined,
        allowedInterfaceIds: editDlg.form.allowedInterfaceIds || undefined, remark: editDlg.form.remark
      })
      editDlg.visible = false
      showSecret(res.data)
    }
    loadList()
  } finally { editDlg.saving = false }
}

const secretDlg = reactive({ visible: false, appKey: '', appSecret: '' })
const showSecret = (c: OpenAppCredential) => {
  secretDlg.appKey = c.appKey || ''
  secretDlg.appSecret = c.appSecret || ''
  secretDlg.visible = true
}
const copySecret = async () => {
  try { await navigator.clipboard.writeText(secretDlg.appSecret); ElMessage.success('已复制 AppSecret') }
  catch { ElMessage.warning('复制失败，请手动选择复制') }
}
const openReset = async (row: OpenAppCredential) => {
  await ElMessageBox.confirm(`重置后旧 AppSecret 立即失效，确定重置「${row.appName || row.appKey}」的密钥吗？`, '重置确认', { type: 'warning' })
  const res: any = await appCredentialResetSecretApi(row.id!)
  showSecret(res.data)
  loadList()
}
const toggleStatus = async (row: OpenAppCredential, v: boolean) => {
  await appCredentialStatusApi(row.id!, v ? 1 : 0)
  row.status = v ? 1 : 0
  ElMessage.success(v ? '已启用' : '已停用')
}
const onDelete = async (row: OpenAppCredential) => {
  await ElMessageBox.confirm(`确定删除凭证「${row.appName || row.appKey}」吗？删除后该 AppKey 立即无法调用。`, '删除确认', { type: 'warning' })
  await appCredentialDeleteApi(row.id!)
  ElMessage.success('已删除')
  loadList()
}

onMounted(() => { loadNodes(); loadList() })
</script>

<style scoped>
.cred-page { padding: 14px; }
.main-card { border-radius: 12px; }
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; }
.toolbar-spacer { flex: 1; }
.tip-bar { margin-bottom: 14px; }
.tip-bar code { background: #f2f4f8; padding: 1px 6px; border-radius: 4px; color: #c0392b; }
.appkey { font-family: ui-monospace, Menlo, monospace; font-weight: 600; color: #2563eb; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.form-hint { margin-left: 10px; color: #909399; font-size: 12px; }
.secret-warn { margin-bottom: 14px; }
.secret-row { display: flex; align-items: center; gap: 12px; margin: 12px 0; }
.secret-label { width: 80px; color: #606266; flex-shrink: 0; }
.secret-val { background: #0f172a; color: #7dd3fc; padding: 8px 12px; border-radius: 8px; font-size: 13px; word-break: break-all; flex: 1; }
.secret-val.secret { color: #fca5a5; }
</style>
