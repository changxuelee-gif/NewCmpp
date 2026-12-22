<template>
  <div class="adapter-page">
    <el-card shadow="never" class="main-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="编码 / 名称 / 备注" clearable style="width:220px" @keyup.enter="loadList" />
        <el-select v-model="query.nodeId" placeholder="全部节点" clearable style="width:170px">
          <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
        </el-select>
        <el-select v-model="query.adapterType" placeholder="适配器类型" clearable style="width:150px">
          <el-option label="文档列表(doc)" value="doc" />
          <el-option label="栏目列表(column)" value="column" />
          <el-option label="自定义(custom)" value="custom" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button :icon="RefreshLeft" @click="resetQuery">重置</el-button>
        <div class="toolbar-spacer" />
        <el-button type="primary" :icon="Plus" @click="openCreate">新建适配器</el-button>
      </div>

      <el-alert type="info" :closable="false" show-icon class="tip-bar">
        <template #title>
          保真旧系统 <b>XAdapterAction / AdapterService</b>：入参字段、查询条件、排序按「外部字段→内部字段」转换（id 保留、无映射去除）；
          出参数据按反转映射「内部→外部」逐行替换。配置落库后可绑定到开放接口（adapterId），运行时自动适配。
        </template>
      </el-alert>

      <el-table :data="list" v-loading="loading" stripe size="default">
        <el-table-column label="适配器编码" min-width="180" show-overflow-tooltip>
          <template #default="{ row }"><span class="code">{{ row.adapterCode }}</span></template>
        </el-table-column>
        <el-table-column label="名称" min-width="150" show-overflow-tooltip prop="adapterName" />
        <el-table-column label="类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="typeTag(row.adapterType)" size="small" effect="plain">{{ typeLabel(row.adapterType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="节点" width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ nodeName(row.nodeId) }}</template>
        </el-table-column>
        <el-table-column label="关联表单/列表" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="rel">表单{{ row.sysFormId || '-' }} / 本地{{ row.localFormId || '-' }} / 列表{{ row.listId || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="(v: boolean) => toggleStatus(row, v)" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑/测试</el-button>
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

    <!-- 编辑抽屉 -->
    <el-drawer v-model="drawer.visible" :title="drawer.isEdit ? '编辑字段适配器' : '新建字段适配器'" size="680px" destroy-on-close>
      <el-form :model="drawer.form" label-width="110px" class="drawer-form">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="所属节点" required>
              <el-select v-model="drawer.form.nodeId" placeholder="选择节点" style="width:100%" :disabled="drawer.isEdit">
                <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="适配器编码" required>
              <el-input v-model="drawer.form.adapterCode" placeholder="如 doc_list_19001" :disabled="drawer.isEdit" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="适配器名称" required>
              <el-input v-model="drawer.form.adapterName" placeholder="如：凤凰FM文档列表适配" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="类型">
              <el-select v-model="drawer.form.adapterType" style="width:100%">
                <el-option label="文档列表 doc" value="doc" />
                <el-option label="栏目列表 column" value="column" />
                <el-option label="自定义 custom" value="custom" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="8"><el-form-item label="系统表单ID"><el-input-number v-model="drawer.form.sysFormId" :min="0" controls-position="right" style="width:100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="本地表单ID"><el-input-number v-model="drawer.form.localFormId" :min="0" controls-position="right" style="width:100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="XList列表ID"><el-input-number v-model="drawer.form.listId" :min="0" controls-position="right" style="width:100%" /></el-form-item></el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="转换脚本Key">
              <el-input v-model="drawer.form.inScriptKey" placeholder="旧 common.docsysform 脚本标识(预留)" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-switch v-model="drawer.form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备注"><el-input v-model="drawer.form.remark" type="textarea" :rows="2" /></el-form-item>

        <el-divider content-position="left">字段映射（外部字段 → 内部字段）</el-divider>
        <div class="map-rows">
          <div v-for="(m, i) in drawer.mapRows" :key="i" class="map-row">
            <el-input v-model="m.external" placeholder="外部字段名(调用方)" size="small" />
            <el-icon class="arrow"><Right /></el-icon>
            <el-input v-model="m.internal" placeholder="内部字段名(库表/XList)" size="small" />
            <el-button link type="danger" :icon="Delete" @click="drawer.mapRows.splice(i, 1)" />
          </div>
          <el-button size="small" :icon="Plus" @click="drawer.mapRows.push({ external: '', internal: '' })">添加映射</el-button>
          <span class="map-hint">id 字段由系统自动保留，无需配置；无映射的入参字段会被剔除（与旧 AdapterService 一致）。</span>
        </div>

        <el-divider content-position="left">在线转换测试</el-divider>
        <el-row :gutter="12">
          <el-col :span="10">
            <el-select v-model="test.direction" style="width:100%">
              <el-option label="入参字段 inFields（逗号分隔）" value="inFields" />
              <el-option label="查询条件 inQuery（value:field）" value="inQuery" />
              <el-option label="排序 inSort（JSON数组）" value="inSort" />
              <el-option label="出参数据 outData（{data:[...]}）" value="outData" />
            </el-select>
          </el-col>
          <el-col :span="14">
            <el-button type="primary" :loading="test.loading" @click="runTransform">执行转换</el-button>
            <el-button v-if="drawer.isEdit && drawer.form.listId" @click="runInvoke">运行时取数测试</el-button>
          </el-col>
        </el-row>
        <el-input v-model="test.value" type="textarea" :rows="3" class="test-input"
          :placeholder="testPlaceholder" />
        <pre v-if="test.result" class="test-result">{{ test.result }}</pre>
      </el-form>

      <template #footer>
        <el-button @click="drawer.visible = false">取消</el-button>
        <el-button type="primary" :loading="drawer.saving" @click="save">保存适配器</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, RefreshLeft, Plus, Delete, Right } from '@element-plus/icons-vue'
import { nodeList } from '@/api/system'
import {
  fieldAdapterPageApi, fieldAdapterDetailApi, fieldAdapterCreateApi, fieldAdapterUpdateApi,
  fieldAdapterDeleteApi, fieldAdapterTransformApi, fieldAdapterInvokeApi,
  type OpenFieldAdapter
} from '@/api/openapi'

const loading = ref(false)
const list = ref<OpenFieldAdapter[]>([])
const total = ref(0)
const nodes = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: null as any, adapterType: '' })

const nodeLabel = (n: any) => `${n.nodeCode || ''} ${n.nodeName || ''}`.trim()
const nodeName = (id: any) => {
  if (!id) return '-'
  const n = nodes.value.find((x) => String(x.id) === String(id))
  return n ? (n.nodeCode || n.nodeName || String(id)) : String(id)
}
const typeLabel = (t?: string) => ({ doc: '文档', column: '栏目', custom: '自定义' } as Record<string, string>)[t || 'custom'] || t
const typeTag = (t?: string) => ({ doc: 'success', column: 'warning', custom: 'info' } as Record<string, string>)[t || 'custom'] || 'info'

const loadNodes = async () => { try { const res: any = await nodeList(); nodes.value = res.data || [] } catch { /* 不阻塞 */ } }
const loadList = async () => {
  loading.value = true
  try {
    const res: any = await fieldAdapterPageApi({
      pageNum: query.pageNum, pageSize: query.pageSize, keyword: query.keyword || undefined,
      nodeId: query.nodeId || undefined, adapterType: query.adapterType || undefined
    })
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally { loading.value = false }
}
const resetQuery = () => { query.keyword = ''; query.nodeId = null; query.adapterType = ''; query.pageNum = 1; loadList() }

const drawer = reactive({
  visible: false, isEdit: false, saving: false,
  form: {
    id: null as any, nodeId: null as any, adapterCode: '', adapterName: '', adapterType: 'custom',
    sysFormId: null as any, localFormId: null as any, listId: null as any,
    inScriptKey: '', status: 1, remark: ''
  },
  mapRows: [] as { external: string; internal: string }[]
})
const openCreate = () => {
  drawer.isEdit = false
  drawer.form = { id: null, nodeId: query.nodeId || null, adapterCode: '', adapterName: '', adapterType: 'custom', sysFormId: null, localFormId: null, listId: null, inScriptKey: '', status: 1, remark: '' }
  drawer.mapRows = []
  test.value = ''; test.result = ''
  drawer.visible = true
}
const openEdit = async (row: OpenFieldAdapter) => {
  const res: any = await fieldAdapterDetailApi(row.id!)
  const d = res.data || {}
  drawer.isEdit = true
  drawer.form = {
    id: d.id, nodeId: d.nodeId ?? null, adapterCode: d.adapterCode || '', adapterName: d.adapterName || '',
    adapterType: d.adapterType || 'custom', sysFormId: d.sysFormId ?? null, localFormId: d.localFormId ?? null,
    listId: d.listId ?? null, inScriptKey: d.inScriptKey || '', status: d.status ?? 1, remark: d.remark || ''
  }
  let rows: { external: string; internal: string }[] = []
  if (d.fieldMap) {
    try { const m = JSON.parse(d.fieldMap); rows = Object.entries(m).map(([external, internal]) => ({ external, internal: String(internal) })) } catch { /* 忽略坏 JSON */ }
  }
  drawer.mapRows = rows
  test.value = ''; test.result = ''
  drawer.visible = true
}
const buildFieldMap = () => {
  const obj: Record<string, string> = {}
  for (const r of drawer.mapRows) {
    const e = r.external.trim(); const i = r.internal.trim()
    if (e) obj[e] = i
  }
  return obj
}
const save = async () => {
  if (!drawer.form.nodeId) { ElMessage.warning('请选择所属节点'); return }
  if (!drawer.form.adapterCode?.trim()) { ElMessage.warning('请填写适配器编码'); return }
  if (!drawer.form.adapterName?.trim()) { ElMessage.warning('请填写适配器名称'); return }
  const fieldMap = JSON.stringify(buildFieldMap())
  drawer.saving = true
  try {
    const payload = { ...drawer.form, fieldMap }
    if (drawer.isEdit) {
      await fieldAdapterUpdateApi(drawer.form.id, payload)
      ElMessage.success('适配器已更新')
    } else {
      await fieldAdapterCreateApi(payload)
      ElMessage.success('适配器已创建')
    }
    drawer.visible = false
    loadList()
  } finally { drawer.saving = false }
}
const toggleStatus = async (row: OpenFieldAdapter, v: boolean) => {
  await fieldAdapterUpdateApi(row.id!, { status: v ? 1 : 0 })
  row.status = v ? 1 : 0
  ElMessage.success(v ? '已启用' : '已停用')
}
const onDelete = async (row: OpenFieldAdapter) => {
  await ElMessageBox.confirm(`确定删除适配器「${row.adapterName}」吗？`, '删除确认', { type: 'warning' })
  await fieldAdapterDeleteApi(row.id!)
  ElMessage.success('已删除')
  loadList()
}

// ---------- 在线测试 ----------
const test = reactive({ direction: 'inFields', value: '', result: '', loading: false })
const testPlaceholder = computed(() => ({
  inFields: '例如：title,amount,id,unknownField',
  inQuery: '例如：凤凰FM:title,100:amount,id:id',
  inSort: '例如：[{"field":"amount","order":"desc"}]',
  outData: '例如：{"totalCount":1,"data":[{"id":1,"title":"内部标题","amount":99}]}'
}[test.direction]))
const pretty = (s: string) => { try { return JSON.stringify(JSON.parse(s), null, 2) } catch { return s } }
const runTransform = async () => {
  if (!test.value.trim()) { ElMessage.warning('请输入测试数据'); return }
  test.loading = true
  try {
    const res: any = await fieldAdapterTransformApi({
      direction: test.direction, value: test.value, fieldMap: buildFieldMap()
    })
    test.result = pretty(String(res.data?.result ?? ''))
  } finally { test.loading = false }
}
const runInvoke = async () => {
  let query: Record<string, unknown> = {}
  if (test.value.trim()) {
    try { query = JSON.parse(test.value) } catch { ElMessage.warning('取数查询需为 JSON 对象'); return }
  }
  test.loading = true
  try {
    const res: any = await fieldAdapterInvokeApi(drawer.form.id, query)
    test.result = pretty(JSON.stringify(res.data || {}))
  } finally { test.loading = false }
}

onMounted(() => { loadNodes(); loadList() })
</script>

<style scoped>
.adapter-page { padding: 14px; }
.main-card { border-radius: 12px; }
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; }
.toolbar-spacer { flex: 1; }
.tip-bar { margin-bottom: 14px; }
.code { font-family: ui-monospace, Menlo, monospace; font-weight: 600; color: #2563eb; }
.rel { color: #909399; font-size: 12px; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
.drawer-form { padding-right: 12px; }
.map-rows { display: flex; flex-direction: column; gap: 8px; margin-bottom: 8px; }
.map-row { display: flex; align-items: center; gap: 8px; }
.arrow { color: #909399; flex-shrink: 0; }
.map-hint { color: #909399; font-size: 12px; margin-top: 4px; }
.test-input { margin-top: 10px; }
.test-result { background: #0f172a; color: #a7f3d0; padding: 12px; border-radius: 8px; font-size: 12px; max-height: 260px; overflow: auto; white-space: pre-wrap; word-break: break-all; margin: 10px 0 0; }
</style>
