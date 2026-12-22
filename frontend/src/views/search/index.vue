<template>
  <div class="page-card search-page">
    <!-- 工具栏 -->
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="索引名称 / core 名" clearable style="width:220px" @keyup.enter="onSearch" />
      <el-select v-model="query.nodeId" placeholder="全部节点" clearable style="width:190px">
        <el-option v-for="n in nodeOptions" :key="n.id" :label="n.nodeName + (n.nodeCode ? ' (' + n.nodeCode + ')' : '')" :value="n.id" />
      </el-select>
      <el-select v-model="query.bizType" placeholder="全部业务域" clearable style="width:140px">
        <el-option label="表单数据 FORM" value="FORM" />
        <el-option label="内容 CONTENT" value="CONTENT" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新建索引</el-button>
    </div>

    <!-- 阶段10d SOLR 引擎状态条: 默认关闭时提示 LOCAL 可用, 启用后显示可达性/版本/延迟 -->
    <el-alert
      :type="solrStatus.enabled ? (solrStatus.reachable ? 'success' : 'warning') : 'info'"
      :closable="false" show-icon style="margin-bottom:12px"
    >
      <div class="solr-bar">
        <span>{{ solrStatus.enabled
          ? (solrStatus.reachable
              ? `SOLR 已启用且可达${solrStatus.version ? '（' + solrStatus.version + '）' : ''}，探测延迟 ${solrStatus.pingMs}ms`
              : 'SOLR 已启用但当前不可达：' + (solrStatus.message || '请检查搜索主机/网络'))
          : 'SOLR 物理搜索引擎默认关闭，当前使用 LOCAL 本地引擎；部署 Solr 并开启 cmpp.search.solr.enabled 后可新建 SOLR 索引。' }}</span>
        <el-button link type="primary" :loading="solrLoading" @click="loadSolrStatus">刷新状态</el-button>
      </div>
    </el-alert>

    <!-- 表格 -->
    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="id" label="ID" width="170" show-overflow-tooltip />
      <el-table-column prop="indexName" label="索引名称" min-width="170" show-overflow-tooltip>
        <template #default="{ row }">
          <el-link type="primary" :underline="false" @click="openTest(row)">{{ row.indexName }}</el-link>
        </template>
      </el-table-column>
      <el-table-column prop="coreName" label="Core 名(节点_表单)" min-width="210" show-overflow-tooltip />
      <el-table-column label="节点" width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ nodeName(row.nodeId) }}</template>
      </el-table-column>
      <el-table-column label="业务域" width="100" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.bizType === 'CONTENT' ? 'success' : 'primary'">
            {{ row.bizType === 'CONTENT' ? '内容' : '表单' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="引擎" width="90" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.engine === 'SOLR' ? 'warning' : 'info'">{{ row.engine || 'LOCAL' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="docCount" label="文档数" width="90" align="center" />
      <el-table-column label="状态" width="96" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusMeta(row.status).type">{{ statusMeta(row.status).text }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="最近同步" width="168">
        <template #default="{ row }">{{ fmt(row.lastSyncTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="230" align="center" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" :loading="row._rebuilding" @click="onRebuild(row)">重建</el-button>
          <el-button link type="primary" @click="openTest(row)">测试</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination
        v-model:current-page="query.pageNum"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next, jumper"
        @size-change="loadData"
        @current-change="loadData"
      />
    </div>

    <!-- 新建/编辑对话框 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑搜索索引' : '新建搜索索引'" width="640px" @closed="onDialogClosed">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="104px">
        <el-form-item label="所属节点" prop="nodeId">
          <el-select v-model="form.nodeId" placeholder="选择节点(频道)" style="width:100%" :disabled="dialog.isEdit">
            <el-option v-for="n in nodeOptions" :key="n.id" :label="n.nodeName + (n.nodeCode ? ' (' + n.nodeCode + ')' : '')" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="业务域" prop="bizType">
          <el-radio-group v-model="form.bizType" :disabled="dialog.isEdit">
            <el-radio value="FORM">表单数据(节点×表单 core)</el-radio>
            <el-radio value="CONTENT">内容(节点内容索引)</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.bizType === 'FORM'" label="表单定义" prop="formId">
          <el-select v-model="form.formId" placeholder="选择已发布表单" style="width:100%" :disabled="dialog.isEdit" filterable>
            <el-option v-for="f in formOptions" :key="f.id" :label="f.formName + ' (' + (f.formCode || f.id) + ')'" :value="f.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="索引名称">
          <el-input v-model="form.indexName" placeholder="留空则按表单名/节点自动生成" maxlength="100" />
        </el-form-item>
        <el-form-item label="检索引擎">
          <el-radio-group v-model="form.engine" :disabled="dialog.isEdit">
            <el-radio value="LOCAL">本地 MySQL 引擎(默认, 开箱即用)</el-radio>
            <el-radio value="SOLR">Solr / SolrCloud(阶段10d 已适配, HTTP REST)</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.engine === 'SOLR'" label="搜索主机">
          <el-input v-model="form.searchHost" placeholder="如 http://10.0.0.10:8983/solr；留空用全局 cmpp.search.solr.default-base-url" />
          <div class="form-tip">节点级 public/privateSearchHosts 优先；集合名=前缀+Core 名，默认无前缀（兼容旧 nodeName_ 前缀可配 collection-prefix）。</div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
        </el-form-item>
        <el-alert type="info" :closable="false" show-icon>
          <template #title>
            新建后请点击「重建」从表单数据/已发布内容全量灌入索引；表单提交/删除会自动增量同步(已建索引时)。
          </template>
        </el-alert>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 测试搜索抽屉 -->
    <el-drawer v-model="test.visible" title="索引测试搜索" size="720px">
      <div v-if="test.row" class="test-box">
        <div class="test-meta">
          <el-tag size="small" type="info">{{ test.row.coreName }}</el-tag>
          <span>文档数 {{ test.row.docCount }}</span>
        </div>
        <el-alert v-if="testResult.message" :title="testResult.message" type="warning" :closable="false" show-icon style="margin:10px 0" />
        <div class="toolbar" style="margin:12px 0">
          <el-input v-model="test.keyword" placeholder="关键词: 空格=AND, #=OR, 前缀-=NOT" clearable style="width:300px" @keyup.enter="loadTest" />
          <el-select v-model="test.sortField" placeholder="排序字段" clearable style="width:130px">
            <el-option label="ID" value="id" />
            <el-option label="标题" value="title" />
            <el-option label="创建时间" value="createTime" />
          </el-select>
          <el-select v-model="test.sortOrder" style="width:110px">
            <el-option label="降序 desc" value="desc" />
            <el-option label="升序 asc" value="asc" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadTest">搜索</el-button>
        </div>
        <el-table :data="testResult.records" v-loading="test.loading" border size="small">
          <el-table-column prop="bizId" label="业务ID" width="160" show-overflow-tooltip />
          <el-table-column prop="title" label="标题" min-width="160" show-overflow-tooltip />
          <el-table-column prop="contentText" label="内容摘要" min-width="260" show-overflow-tooltip />
        </el-table>
        <div class="pagination">
          <el-pagination
            v-model:current-page="test.pageNum"
            v-model:page-size="test.pageSize"
            :total="testResult.total"
            :page-sizes="[10, 20, 50]"
            layout="total, prev, pager, next"
            @current-change="loadTest"
          />
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import {
  searchIndexPage, searchIndexCreate, searchIndexUpdate, searchIndexRemove,
  searchIndexRebuild, searchIndexTest, searchSolrStatus
} from '@/api/search'
import { nodeList } from '@/api/system'
import { formPage } from '@/api/business'

// 搜索索引管理(阶段 9b-5a, 开发者 licx 2026-12)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const nodeOptions = ref<any[]>([])
const formOptions = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', nodeId: null as string | null, bizType: '' })

// 阶段10d SOLR 引擎状态条
const solrLoading = ref(false)
const solrStatus = reactive<{ enabled: boolean; reachable: boolean; pingMs: number; version: string | null; message: string; defaultBaseUrl: string }>({
  enabled: false, reachable: false, pingMs: -1, version: null, message: '', defaultBaseUrl: ''
})
const loadSolrStatus = async () => {
  solrLoading.value = true
  try {
    const res = await searchSolrStatus()
    Object.assign(solrStatus, res.data || {})
  } catch {
    // 状态查询失败不阻塞索引管理页
  } finally {
    solrLoading.value = false
  }
}

const loadData = async () => {
  loading.value = true
  try {
    const res = await searchIndexPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      nodeId: query.nodeId || undefined,
      bizType: query.bizType || undefined
    })
    list.value = (res.data.records || []).map((r: any) => ({ ...r, _rebuilding: false }))
    total.value = Number(res.data.total)
  } finally {
    loading.value = false
  }
}

const loadNodes = async () => {
  try {
    const res = await nodeList()
    nodeOptions.value = res.data || []
  } catch { /* 节点下拉失败不阻塞 */ }
}
const loadForms = async () => {
  try {
    const res = await formPage({ pageNum: 1, pageSize: 300, status: 1 })
    formOptions.value = res.data.records || []
  } catch { /* 表单下拉失败不阻塞 */ }
}

const nodeName = (id: string) => {
  const n = nodeOptions.value.find((x) => String(x.id) === String(id))
  return n ? n.nodeName : (id ? '节点#' + id : '-')
}
const fmt = (v: any) => {
  if (!v) return '-'
  if (typeof v === 'string') return v.replace('T', ' ').slice(0, 19)
  if (Array.isArray(v)) {
    const [y, m, d, h = 0, mi = 0, s = 0] = v
    const p = (x: number) => String(x).padStart(2, '0')
    return `${y}-${p(m)}-${p(d)} ${p(h)}:${p(mi)}:${p(s)}`
  }
  return String(v)
}
const statusMeta = (s: number) => {
  if (s === 2) return { text: '重建中', type: 'warning' as const }
  if (s === 1) return { text: '停用', type: 'info' as const }
  return { text: '正常', type: 'success' as const }
}

const onSearch = () => { query.pageNum = 1; loadData() }
const resetQuery = () => {
  query.keyword = ''; query.nodeId = null; query.bizType = ''; query.pageNum = 1; loadData()
}

// ---------- 新增/编辑 ----------
const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({
  id: undefined as string | undefined,
  nodeId: null as string | null,
  bizType: 'FORM',
  formId: null as string | null,
  indexName: '',
  engine: 'LOCAL',
  searchHost: '',
  remark: ''
})
const form = reactive(emptyForm())
const rules: FormRules = {
  nodeId: [{ required: true, message: '请选择所属节点', trigger: 'change' }],
  bizType: [{ required: true, message: '请选择业务域', trigger: 'change' }],
  formId: [{ required: true, message: '表单索引必须选择表单', trigger: 'change' }]
}

const openCreate = () => { Object.assign(form, emptyForm()); dialog.isEdit = false; dialog.visible = true }
const openEdit = (row: any) => {
  Object.assign(form, emptyForm(), {
    id: row.id, nodeId: row.nodeId, bizType: row.bizType, formId: row.formId,
    indexName: row.indexName, engine: row.engine || 'LOCAL', searchHost: row.searchHost || '', remark: row.remark || ''
  })
  dialog.isEdit = true
  dialog.visible = true
}
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    const payload: Record<string, unknown> = {
      nodeId: form.nodeId, bizType: form.bizType, formId: form.bizType === 'FORM' ? form.formId : null,
      indexName: form.indexName || null, engine: form.engine,
      searchHost: form.engine === 'SOLR' ? form.searchHost : null, remark: form.remark || null
    }
    if (dialog.isEdit) {
      await searchIndexUpdate({ id: form.id, ...payload })
    } else {
      await searchIndexCreate(payload)
    }
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally { saving.value = false }
}
const onDialogClosed = () => formRef.value?.resetFields()

// ---------- 重建 / 删除 ----------
const onRebuild = async (row: any) => {
  await ElMessageBox.confirm(`确认全量重建索引「${row.indexName}」？将从业务数据重新抽取并覆盖现有文档。`, '重建确认', { type: 'warning' })
  row._rebuilding = true
  try {
    const res = await searchIndexRebuild(row.id)
    const d = res.data || {}
    ElMessage.success(`重建完成：${d.docCount ?? 0} 条文档，耗时 ${d.costMs ?? 0}ms`)
    loadData()
  } finally { row._rebuilding = false }
}
const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除索引「${row.indexName}」？其索引文档将一并删除（不影响原始业务数据）。`, '删除确认', { type: 'warning' })
  await searchIndexRemove(row.id)
  ElMessage.success('已删除')
  loadData()
}

// ---------- 测试搜索 ----------
const test = reactive({ visible: false, row: null as any, keyword: '', sortField: 'id', sortOrder: 'desc', pageNum: 1, pageSize: 10, loading: false })
const testResult = reactive<{ records: any[]; total: number; message: string }>({ records: [], total: 0, message: '' })
const openTest = (row: any) => {
  test.row = row; test.keyword = ''; test.sortField = 'id'; test.sortOrder = 'desc'; test.pageNum = 1; test.pageSize = 10
  testResult.records = []; testResult.total = 0; testResult.message = ''
  test.visible = true
  loadTest()
}
const loadTest = async () => {
  if (!test.row) return
  test.loading = true
  try {
    const res = await searchIndexTest(test.row.id, {
      keyword: test.keyword || undefined,
      sortField: test.sortField || undefined,
      sortOrder: test.sortOrder,
      pageNum: test.pageNum, pageSize: test.pageSize
    })
    testResult.records = res.data.records || []
    testResult.total = Number(res.data.total)
    testResult.message = res.data.message || ''
  } finally { test.loading = false }
}

onMounted(() => { loadData(); loadNodes(); loadForms(); loadSolrStatus() })
</script>

<style scoped>
.search-page .toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 14px; }
.search-page .spacer { flex: 1; }
.search-page .pagination { display: flex; justify-content: flex-end; margin-top: 14px; }
.test-meta { display: flex; align-items: center; gap: 12px; color: #64748b; font-size: 13px; }
.test-box .toolbar { margin: 12px 0; }
.solr-bar { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.form-tip { font-size: 12px; color: #94a3b8; line-height: 1.5; margin-top: 4px; }
</style>
