<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="标题关键字" clearable style="width:220px" @keyup.enter="loadData" />
      <el-select v-model="query.status" placeholder="状态" clearable style="width:130px" @change="loadData">
        <el-option label="草稿" :value="0" />
        <el-option label="待审核" :value="1" />
        <el-option label="已发布" :value="2" />
        <el-option label="已下线" :value="3" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新增内容</el-button>
    </div>

    <!-- 不使用 fixed="right": 窄视口下悬浮操作列会遮挡状态等中间列; 标题列 min-width 弹性拉伸使操作列贴右, 超宽时正常横向滚动 (licx 2026-12) -->
    <el-table :data="list" v-loading="loading" border stripe style="width:100%">
      <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
      <el-table-column prop="author" label="作者" width="72" />
      <el-table-column prop="source" label="来源" width="96" show-overflow-tooltip />
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="viewCount" label="浏览" width="64" align="center" />
      <el-table-column prop="publishTime" label="发布时间" width="142" />
      <el-table-column label="操作" width="200" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="row.status !== 2" link type="success" @click="onPublish(row)">发布</el-button>
          <el-button v-if="row.status === 2" link type="warning" @click="onOffline(row)">下线</el-button>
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

    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑内容' : '新增内容'" width="720px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" />
        </el-form-item>
        <el-form-item label="副标题">
          <el-input v-model="form.subtitle" />
        </el-form-item>
        <el-form-item label="摘要">
          <el-input v-model="form.summary" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="封面图URL">
          <el-input v-model="form.coverUrl" placeholder="https://..." />
        </el-form-item>
        <el-form-item label="作者">
          <el-input v-model="form.author" />
        </el-form-item>
        <el-form-item label="来源">
          <el-input v-model="form.source" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width:100%">
            <el-option label="草稿" :value="0" />
            <el-option label="待审核" :value="1" />
            <el-option label="已发布" :value="2" />
            <el-option label="已下线" :value="3" />
          </el-select>
        </el-form-item>
        <el-form-item label="正文HTML">
          <el-input v-model="form.contentHtml" type="textarea" :rows="8" placeholder="支持 HTML 片段" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { contentPage, contentCreate, contentUpdate, contentDelete, contentPublish, contentOffline } from '@/api/business'

// 内容管理 (licx 2026-12)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: undefined as number | undefined })

const statusText = (s: number) => ({ 0: '草稿', 1: '待审核', 2: '已发布', 3: '已下线' } as Record<number, string>)[s] || '未知'
const statusType = (s: number) => ({ 0: 'info', 1: 'warning', 2: 'success', 3: 'danger' } as Record<number, string>)[s] || 'info'

const loadData = async () => {
  loading.value = true
  try {
    const res = await contentPage(query)
    list.value = res.data.records
    total.value = res.data.total
  } finally { loading.value = false }
}
const resetQuery = () => { query.keyword = ''; query.status = undefined; query.pageNum = 1; loadData() }

const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({
  id: undefined as number | string | undefined,
  title: '', subtitle: '', summary: '', coverUrl: '', author: '', source: '',
  status: 0, sortNo: 0, contentHtml: ''
})
const form = reactive(emptyForm())
const rules: FormRules = { title: [{ required: true, message: '请输入标题', trigger: 'blur' }] }

const openCreate = () => { Object.assign(form, emptyForm()); dialog.isEdit = false; dialog.visible = true }
const openEdit = (row: any) => { Object.assign(form, emptyForm(), row); dialog.isEdit = true; dialog.visible = true }
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (dialog.isEdit) await contentUpdate(form)
    else await contentCreate(form)
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally { saving.value = false }
}
const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除内容「${row.title}」？`, '删除确认', { type: 'warning' })
  await contentDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}
const onPublish = async (row: any) => {
  await contentPublish(row.id)
  ElMessage.success('已发布')
  loadData()
}
const onOffline = async (row: any) => {
  await contentOffline(row.id)
  ElMessage.success('已下线')
  loadData()
}

onMounted(loadData)
</script>
