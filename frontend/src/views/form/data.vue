<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button :icon="Back" @click="router.push('/form')">返回</el-button>
      <span class="page-title">{{ formName }} · 数据列表</span>
      <div class="spacer" />
      <el-input v-model="query.keyword" placeholder="关键字搜索" clearable style="width:180px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <el-button :icon="Download" :loading="exporting" @click="onExportCsv">导出CSV</el-button>
      <el-button :icon="RefreshLeft" @click="onRollbackBatch">批次回滚</el-button>
      <el-button type="primary" :icon="Plus" @click="goFill">新增填报</el-button>
    </div>

    <!-- 阶段5: 列表视图动态查询区(由 listConfig.searchFields / 字段 searchable 驱动) -->
    <div v-if="searchFields.length" class="filter-bar">
      <el-form :inline="true" size="small" class="filter-form">
        <el-form-item v-for="sf in searchFields" :key="sf.field" :label="sf.label">
          <el-select
            v-if="isChoice(sf.type)"
            v-model="filters[sf.field]"
            clearable
            placeholder="全部"
            style="width:150px"
          >
            <el-option v-for="o in sf.options || []" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-input
            v-else
            v-model="filters[sf.field]"
            clearable
            :placeholder="`搜索${sf.label}`"
            style="width:150px"
            @keyup.enter="loadData"
          />
        </el-form-item>
        <el-form-item v-if="sortFields.length" label="排序">
          <el-select v-model="sort.field" clearable placeholder="默认ID倒序" style="width:150px">
            <el-option v-for="sf in sortFields" :key="sf.field" :label="sf.label" :value="sf.field" />
          </el-select>
          <el-select v-model="sort.order" style="width:92px;margin-left:8px">
            <el-option label="降序" value="desc" />
            <el-option label="升序" value="asc" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="loadData">应用</el-button>
        </el-form-item>
      </el-form>
    </div>

    <el-table :data="rows" v-loading="loading" border stripe style="width:100%">
      <el-table-column
        v-for="f in visibleFields"
        :key="f.field"
        :prop="f.field"
        :label="f.label"
        :min-width="columnWidth(f.type)"
        show-overflow-tooltip
      >
        <template #default="{ row }">{{ formatCell(row, f) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="92" align="center">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status).type" size="small">{{ statusTag(row.status).text }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="104" align="center" class-name="op-col">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
          <el-button link type="danger" size="small" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无数据，点击右上角「新增填报」" />
      </template>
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

    <!-- 数据详情 -->
    <el-dialog v-model="detail.visible" title="表单数据详情" width="640px">
      <el-descriptions :column="1" border v-if="detail.row">
        <el-descriptions-item v-for="f in fields" :key="f.field" :label="f.label">
          {{ formatCell(detail.row, f) || '—' }}
        </el-descriptions-item>
        <el-descriptions-item label="业务键">{{ detail.row.bizKey || '—' }}</el-descriptions-item>
        <el-descriptions-item label="迁移批次">{{ detail.row.batchId || '—' }}</el-descriptions-item>
        <el-descriptions-item label="提交时间">{{ detail.row.createTime }}</el-descriptions-item>
      </el-descriptions>
      <el-divider />
      <div class="json-title">原始 JSON</div>
      <pre class="json-pre">{{ detail.row?.dataJson }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Search, Refresh, Plus, Download, RefreshLeft } from '@element-plus/icons-vue'
import { formGet, formDataPage, formDataDetail, formDataDelete, formDataExportCsv, formDataRollbackBatch } from '@/api/business'

// 阶段2 表单数据列表(动态列); 阶段5 增加列表视图动态过滤/排序/CSV/批次回滚 (licx 2026-12)
const route = useRoute()
const router = useRouter()
const formId = route.params.id as string

const loading = ref(false)
const exporting = ref(false)
const rows = ref<any[]>([])
const total = ref(0)
const fields = ref<any[]>([])
const listConfig = ref<any>({})
const formName = ref('')
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })
const filters = reactive<Record<string, string>>({})
const sort = reactive({ field: '', order: 'desc' })
const detail = reactive({ visible: false, row: null as any })

// 解析每行 dataJson 为对象并缓存
const parsedCache = new Map<string, Record<string, any>>()
const parseRow = (row: any) => {
  if (parsedCache.has(row.id)) return parsedCache.get(row.id)!
  let obj: Record<string, any> = {}
  try { obj = row.dataJson ? JSON.parse(row.dataJson) : {} } catch { obj = {} }
  parsedCache.set(row.id, obj)
  return obj
}

// 列表视图搜索字段: 优先 listConfig.searchFields, 兜底字段级 searchable
const searchFields = computed(() => {
  const cfg = listConfig.value || {}
  const names: string[] = Array.isArray(cfg.searchFields) ? cfg.searchFields : []
  if (names.length) {
    return names.map((n: string) => fields.value.find(f => f.field === n)).filter(Boolean)
  }
  return fields.value.filter(f => f.searchable)
})

// 可排序字段: 优先 listConfig.sortFields, 兜底字段级 sortable
const sortFields = computed(() => {
  const cfg = listConfig.value || {}
  const names: string[] = Array.isArray(cfg.sortFields) ? cfg.sortFields : []
  if (names.length) {
    return names.map((n: string) => fields.value.find(f => f.field === n)).filter(Boolean)
  }
  return fields.value.filter(f => f.sortable)
})

// 表格展示列: 优先 listConfig.columns 顺序, 过滤 listShow=false
const visibleFields = computed(() => {
  const cfg = listConfig.value || {}
  const cols: string[] = Array.isArray(cfg.columns) ? cfg.columns : []
  if (cols.length) {
    const ordered = cols.map((n: string) => fields.value.find(f => f.field === n)).filter(Boolean)
    return ordered.filter((f: any) => f.listShow !== false)
  }
  return fields.value.filter(f => f.listShow !== false)
})

const isChoice = (t: string) => ['select', 'radio', 'checkbox'].includes(t)

// 表单数据状态: 0草稿 1已提交 2审批通过 3审批驳回(阶段2 工作流回写)
const statusTag = (status: number) => {
  switch (status) {
    case 1: return { type: 'warning', text: '已提交' }
    case 2: return { type: 'success', text: '审批通过' }
    case 3: return { type: 'danger', text: '审批驳回' }
    default: return { type: 'info', text: '草稿' }
  }
}

// 选择类字段: 存储 value, 列表展示时按 schema options 映射为中文 label
const optionLabel = (f: any, val: any) => {
  const opt = (f.options || []).find((o: any) => String(o.value) === String(val))
  return opt ? opt.label : String(val)
}

const formatCell = (row: any, f: any) => {
  const obj = parseRow(row)
  const v = obj[f.field]
  if (v === undefined || v === null || v === '') return ''
  if (f.type === 'switch') return v ? '是' : '否'
  if (f.type === 'select' || f.type === 'radio') return optionLabel(f, v)
  if (f.type === 'checkbox') {
    const arr = Array.isArray(v) ? v : [v]
    return arr.map((x: any) => optionLabel(f, x)).join('、')
  }
  if (Array.isArray(v)) return v.join('、')
  return String(v)
}

// 按控件类型给紧凑最小宽度
const columnWidth = (type: string) => {
  if (type === 'input' || type === 'textarea') return 90
  if (type === 'number') return 60
  if (type === 'select' || type === 'radio') return 80
  if (type === 'checkbox') return 108
  if (type === 'date' || type === 'datetime') return 120
  if (type === 'switch') return 82
  return 90
}

// 组装查询参数(分页与导出复用); filters 序列化为 JSON 字符串供后端白名单解析
const buildQueryParams = (withPage: boolean) => {
  const p: Record<string, any> = { keyword: query.keyword }
  if (withPage) {
    p.pageNum = query.pageNum
    p.pageSize = query.pageSize
  }
  const f: Record<string, string> = {}
  Object.keys(filters).forEach(k => {
    const v = filters[k]
    if (v !== undefined && v !== null && String(v).trim() !== '') f[k] = String(v).trim()
  })
  if (Object.keys(f).length) p.filters = JSON.stringify(f)
  if (sort.field) {
    p.sortField = sort.field
    p.sortOrder = sort.order
  }
  return p
}

const loadData = async () => {
  loading.value = true
  parsedCache.clear()
  try {
    const res = await formDataPage(formId, buildQueryParams(true))
    rows.value = res.data.records
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}

const resetQuery = () => {
  query.keyword = ''
  query.pageNum = 1
  Object.keys(filters).forEach(k => { filters[k] = '' })
  sort.field = ''
  sort.order = 'desc'
  loadData()
}

// CSV 导出(带 Authorization, blob 下载; 后端输出 UTF-8 BOM)
const onExportCsv = async () => {
  exporting.value = true
  try {
    const resp = await formDataExportCsv(formId, buildQueryParams(false))
    const blob = new Blob([resp.data], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `form-${formId}-data.csv`
    a.click()
    URL.revokeObjectURL(url)
    ElMessage.success('CSV 已导出')
  } finally {
    exporting.value = false
  }
}

// 按迁移批次回滚(逻辑删除, 可在库中恢复)
const onRollbackBatch = async () => {
  try {
    const { value } = await ElMessageBox.prompt('请输入要回滚的迁移批次号(batchId)', '批次回滚', {
      confirmButtonText: '确认回滚',
      cancelButtonText: '取消',
      inputPlaceholder: '如 B20261218004200',
      inputValidator: (v: string) => !!v?.trim() || '批次号不能为空'
    })
    const res = await formDataRollbackBatch(value.trim())
    ElMessage.success(`批次 ${value.trim()} 已回滚，逻辑删除 ${res.data} 条`)
    loadData()
  } catch { /* 用户取消 */ }
}

const openDetail = async (row: any) => {
  const res = await formDataDetail(row.id)
  detail.row = res.data
  detail.visible = true
}

const onDelete = async (row: any) => {
  await ElMessageBox.confirm('确认删除该条表单数据？', '删除确认', { type: 'warning' })
  await formDataDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

const goFill = () => router.push(`/form/fill/${formId}`)

onMounted(async () => {
  const res = await formGet(formId)
  formName.value = res.data.formName
  if (res.data.configJson) {
    try {
      const cfg = JSON.parse(res.data.configJson)
      fields.value = cfg.fields || []
      listConfig.value = cfg.listConfig || {}
      // 初始化动态过滤键
      searchFields.value.forEach((sf: any) => { if (!(sf.field in filters)) filters[sf.field] = '' })
    } catch { fields.value = [] }
  }
  loadData()
})
</script>

<style scoped>
.page-title { font-size: 15px; font-weight: 600; color: #1e293b; }
.filter-bar { background: #f8fafc; border: 1px solid #eef2f7; border-radius: 10px; padding: 10px 12px 0; margin-bottom: 12px; }
.filter-form { display: flex; flex-wrap: wrap; }
.json-title { font-size: 13px; font-weight: 600; color: #475569; margin-bottom: 8px; }
.json-pre { background: #0f172a; color: #dbeafe; border-radius: 8px; padding: 12px; font-size: 12px; max-height: 260px; overflow: auto; white-space: pre-wrap; word-break: break-all; }
:deep(.op-col .cell) { padding-left: 4px; padding-right: 4px; white-space: nowrap; display: flex; justify-content: center; gap: 2px; }
:deep(.op-col .el-button) { padding: 2px 5px; margin: 0; font-size: 12px; height: auto; }
</style>
