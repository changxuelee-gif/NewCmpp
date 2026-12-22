<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="表单名称 / 编码" clearable style="width:240px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button :icon="Upload" :loading="importing" @click="triggerImportLegacy">导入旧表单</el-button>
      <input ref="legacyFileRef" type="file" accept=".json,application/json" style="display:none" @change="onImportLegacyFile" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新增表单</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="formCode" label="表单编码" width="120" show-overflow-tooltip />
      <el-table-column prop="formName" label="表单名称" min-width="110" show-overflow-tooltip />
      <el-table-column label="状态" width="72" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">{{ row.status === 1 ? '已发布' : '草稿' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="version" label="版本" width="54" align="center" />
      <el-table-column prop="updateTime" label="更新时间" width="150" />
      <el-table-column label="操作" width="268" align="center" class-name="op-col">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="goDesigner(row)">设计</el-button>
          <el-button link type="success" size="small" @click="goFill(row)">填报</el-button>
          <el-button link type="warning" size="small" @click="goData(row)">数据</el-button>
          <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
          <el-button link type="info" size="small" @click="onExportDef(row)">导出</el-button>
          <el-button link type="danger" size="small" @click="onDelete(row)">删除</el-button>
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

    <!-- 表单定义新增/编辑 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑表单定义' : '新增表单定义'" width="640px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="表单编码" prop="formCode">
          <el-input v-model="form.formCode" :disabled="dialog.isEdit" placeholder="如 article_publish, 对齐旧 formId" />
        </el-form-item>
        <el-form-item label="表单名称" prop="formName">
          <el-input v-model="form.formName" />
        </el-form-item>
        <el-form-item label="所属节点">
          <el-select v-model="form.nodeId" placeholder="选择节点" style="width:100%">
            <el-option v-for="n in nodes" :key="n.id" :label="`${n.nodeName} (${n.nodeCode})`" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="已发布" inactive-text="草稿" />
        </el-form-item>
        <el-form-item label="设计器JSON">
          <el-input v-model="form.configJson" type="textarea" :rows="8" placeholder='{"fieldsConfig":{"fieldsConfig":[]}}' />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 表单数据抽屉 -->
    <el-drawer v-model="dataDrawer.visible" :title="`表单数据 - ${dataDrawer.formName}`" size="62%">
      <div class="toolbar">
        <el-button type="primary" :icon="Plus" @click="openDataCreate">新增数据</el-button>
        <el-button :icon="Refresh" @click="loadDataList">刷新</el-button>
      </div>
      <el-table :data="dataList" v-loading="dataLoading" border stripe size="small">
        <el-table-column prop="bizKey" label="业务键" width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '已提交' : '草稿' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="dataJson" label="数据 JSON" min-width="280" show-overflow-tooltip />
        <el-table-column prop="createTime" label="创建时间" width="170" />
      </el-table>
      <div class="pagination">
        <el-pagination
          v-model:current-page="dataQuery.pageNum"
          v-model:page-size="dataQuery.pageSize"
          :total="dataTotal"
          layout="total, prev, pager, next"
          @current-change="loadDataList"
        />
      </div>
    </el-drawer>

    <!-- 新增表单数据 -->
    <el-dialog v-model="dataDialog.visible" title="新增表单数据" width="600px">
      <el-form label-width="96px">
        <el-form-item label="业务键">
          <el-input v-model="dataForm.bizKey" placeholder="可选, 对齐旧 dataId" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="dataForm.status" style="width:100%">
            <el-option label="草稿" :value="0" />
            <el-option label="已提交" :value="1" />
          </el-select>
        </el-form-item>
        <el-form-item label="数据 JSON">
          <el-input v-model="dataForm.dataJson" type="textarea" :rows="10" placeholder='{"title":"示例","content":"..."}' />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dataDialog.visible = false">取消</el-button>
        <el-button type="primary" @click="onSaveData">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus, Upload, Download } from '@element-plus/icons-vue'
import { formPage, formCreate, formUpdate, formDelete, formDataPage, formDataSave, formImportLegacy, formGet } from '@/api/business'
import { nodeList } from '@/api/system'

// 表单引擎 (licx 2026-12)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })
const nodes = ref<any[]>([])

const loadData = async () => {
  loading.value = true
  try {
    const res = await formPage(query)
    list.value = res.data.records
    total.value = res.data.total
  } finally { loading.value = false }
}
const resetQuery = () => { query.keyword = ''; query.pageNum = 1; loadData() }

const router = useRouter()
const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({ id: undefined as number | string | undefined, formCode: '', formName: '', nodeId: undefined as number | string | undefined, status: 0, version: 1, configJson: '', remark: '' })
const form = reactive(emptyForm())
const rules: FormRules = {
  formCode: [{ required: true, message: '请输入表单编码', trigger: 'blur' }],
  formName: [{ required: true, message: '请输入表单名称', trigger: 'blur' }]
}
const openCreate = () => { Object.assign(form, emptyForm()); dialog.isEdit = false; dialog.visible = true }
const openEdit = (row: any) => { Object.assign(form, emptyForm(), row); dialog.isEdit = true; dialog.visible = true }
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (dialog.isEdit) {
      await formUpdate(form)
      ElMessage.success('保存成功')
      dialog.visible = false
      loadData()
    } else {
      const res = await formCreate(form)
      ElMessage.success('创建成功，进入设计器')
      dialog.visible = false
      loadData()
      // 新建后直达可视化设计器
      router.push(`/form/designer/${res.data}`)
    }
  } finally { saving.value = false }
}

// 阶段2: 跳转设计器 / 动态填报 / 数据列表
const goDesigner = (row: any) => router.push(`/form/designer/${row.id}`)
const goFill = (row: any) => router.push(`/form/fill/${row.id}`)
const goData = (row: any) => router.push(`/form/data/${row.id}`)
const onDelete = async (row: any) => {
  await formDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

// 阶段5: 导入旧 CMPP cmpp_formconfig 导出的 legacy_forms.json (export_legacy_forms.py 产物)
const legacyFileRef = ref<HTMLInputElement>()
const importing = ref(false)
const triggerImportLegacy = () => legacyFileRef.value?.click()
const onImportLegacyFile = (e: Event) => {
  const file = (e.target as HTMLInputElement).files?.[0]
  if (!file) return
  const reader = new FileReader()
  reader.onload = async () => {
    try {
      const parsed = JSON.parse(String(reader.result))
      const arr: any[] = Array.isArray(parsed) ? parsed : (parsed.forms || [])
      if (!arr.length) { ElMessage.warning('文件中没有表单定义'); return }
      // 映射导出器产物 -> 后端 /import/legacy 入参; config 原样序列化为 legacyConfig
      const forms = arr.map((x: any) => ({
        formCode: String(x.formId),
        formName: x.formName || x.name || `表单_${x.formId}`,
        tableName: x.tableName || `frm_${x.formId}`,
        nodeId: x.nodeId ?? x.nodeid,
        legacyConfig: typeof x.config === 'string' ? x.config : JSON.stringify(x.config ?? {})
      }))
      importing.value = true
      const res = await formImportLegacy(forms)
      const results = res.data || []
      const created = results.filter((r: any) => r.action === 'created').length
      const updated = results.filter((r: any) => r.action === 'updated').length
      const failed = results.filter((r: any) => r.action === 'failed').length
      const failDetail = results.filter((r: any) => r.action === 'failed')
        .map((r: any) => `· ${r.formCode || '?'}: ${r.error}`).join('\n')
      await ElMessageBox.alert(
        `导入完成：新增 ${created} 套，更新 ${updated} 套，失败 ${failed} 套。` +
        (failDetail ? `\n${failDetail}` : ''),
        '旧表单导入结果', { confirmButtonText: '知道了' }
      )
      loadData()
    } catch (err: any) {
      ElMessage.error('导入失败：' + (err?.message || '文件解析错误'))
    } finally {
      importing.value = false
      ;(e.target as HTMLInputElement).value = ''
    }
  }
  reader.readAsText(file)
}

// 导出表单定义 JSON(迁移/备份)
const onExportDef = async (row: any) => {
  const res = await formGet(row.id)
  const blob = new Blob([JSON.stringify(res.data, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${row.formCode || row.id}-form-def.json`
  a.click()
  URL.revokeObjectURL(url)
}

// 表单数据抽屉
const dataLoading = ref(false)
const dataList = ref<any[]>([])
const dataTotal = ref(0)
const dataDrawer = reactive({ visible: false, formId: '' as number | string, formName: '' })
const dataQuery = reactive({ pageNum: 1, pageSize: 10 })
const openData = (row: any) => {
  dataDrawer.formId = row.id
  dataDrawer.formName = row.formName
  dataDrawer.visible = true
  dataQuery.pageNum = 1
  loadDataList()
}
const loadDataList = async () => {
  dataLoading.value = true
  try {
    const res = await formDataPage(dataDrawer.formId, dataQuery)
    dataList.value = res.data.records
    dataTotal.value = res.data.total
  } finally { dataLoading.value = false }
}

// 新增数据
const dataDialog = reactive({ visible: false })
const dataForm = reactive({ formId: '' as number | string, bizKey: '', dataJson: '', status: 0 })
const openDataCreate = () => {
  dataForm.formId = dataDrawer.formId
  dataForm.bizKey = ''
  dataForm.dataJson = ''
  dataForm.status = 0
  dataDialog.visible = true
}
const onSaveData = async () => {
  if (!dataForm.dataJson) { ElMessage.warning('请填写数据 JSON'); return }
  try { JSON.parse(dataForm.dataJson) } catch { ElMessage.error('数据 JSON 格式不正确'); return }
  await formDataSave(dataForm)
  ElMessage.success('数据已保存')
  dataDialog.visible = false
  loadDataList()
}

onMounted(async () => {
  loadData()
  const n = await nodeList()
  nodes.value = n.data
})
</script>

<style scoped>
/* 阶段2: 操作列紧凑排布, 保证窄视口下五个动作首屏可见 (licx 2026-12)
   el-table 的 td 由 Element 渲染, 需 :deep 穿透 scoped 限制 */
:deep(.op-col .cell) { padding-left: 4px; padding-right: 4px; white-space: nowrap; display: flex; justify-content: center; gap: 2px; }
:deep(.op-col .el-button) { padding: 2px 4px; margin: 0; font-size: 12px; height: auto; }
</style>
