<template>
  <div class="publish-page-page">
    <el-card shadow="never" class="glass-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="页面名称 / 编码 / URL" clearable style="width:250px" @keyup.enter="loadList" />
        <el-select v-model="query.status" placeholder="状态" clearable style="width:130px">
          <el-option label="草稿" :value="0" />
          <el-option label="已发布" :value="1" />
          <el-option label="已下线" :value="2" />
        </el-select>
        <el-select v-model="query.source" placeholder="来源" clearable style="width:140px">
          <el-option label="手工新建" value="manual" />
          <el-option label="旧 v1 迁移" value="legacy_v1" />
          <el-option label="旧 v2 迁移" value="legacy_v2" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
        <div style="flex:1"></div>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建页面</el-button>
      </div>

      <el-table :data="list" v-loading="loading" stripe style="margin-top:14px">
        <el-table-column prop="pageName" label="页面名称" min-width="170" show-overflow-tooltip />
        <el-table-column prop="pageCode" label="页面编码" width="170" show-overflow-tooltip />
        <el-table-column prop="pageUrl" label="访问路径" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.pageUrl || '—' }}</template>
        </el-table-column>
        <el-table-column label="绑定模板" width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ tplName(row.templateId) }}</template>
        </el-table-column>
        <el-table-column label="缓存" width="80" align="center">
          <template #default="{ row }">{{ row.cacheSeconds > 0 ? row.cacheSeconds + 's' : '关' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="来源" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="sourceType(row.source)" size="small" effect="plain">{{ sourceText(row.source) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="165" />
        <el-table-column label="操作" width="330" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="success" :disabled="row.status !== 1 || !row.templateId" :title="!row.templateId ? '该页面尚未绑定模板, 请先编辑绑定模板后再预览' : ''" @click="onPreview(row)">预览</el-button>
            <el-button v-if="row.status !== 1" link type="primary" @click="onPublish(row)">发布</el-button>
            <el-button v-else link type="warning" @click="onOffline(row)">下线</el-button>
            <el-button link type="info" @click="onEvict(row)">清缓存</el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onRemove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        style="margin-top:14px;justify-content:flex-end"
        background layout="total, sizes, prev, pager, next, jumper"
        :total="total" v-model:current-page="query.pageNum" v-model:page-size="query.pageSize"
        :page-sizes="[10, 20, 50]" @current-change="loadList" @size-change="loadList" />
    </el-card>

    <!-- 新建/编辑页面 -->
    <el-dialog v-model="editVisible" :title="form.id ? '编辑页面' : '新建页面'" width="920px" @closed="onEditClosed">
      <el-form :model="form" label-width="104px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="页面编码" required>
              <el-input v-model="form.pageCode" :disabled="!!form.id" placeholder="如 home_index(前台 /p/编码)" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="页面名称" required>
              <el-input v-model="form.pageName" placeholder="如 首页 / 专题详情" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="访问路径">
              <el-input v-model="form.pageUrl" placeholder="兼容旧 URL, 如 /fm/read/getHotWords.html" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="绑定域名">
              <el-input v-model="form.domain" placeholder="如 ifm.ifeng.com(可空)" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="绑定模板" required>
              <el-select v-model="form.templateId" filterable placeholder="选择 FreeMarker 模板" style="width:100%">
                <el-option v-for="t in tplOptions" :key="t.id" :label="`${t.templateName} (${t.templateCode})`" :value="t.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="数据池脚本">
              <el-select v-model="form.dataScriptId" filterable clearable placeholder="可选: 阶段7 脚本(返回 JSON 合并数据池)" style="width:100%">
                <el-option v-for="s in scriptOptions" :key="s.id" :label="`${s.scriptName} (${s.scriptCode})`" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="缓存秒数">
              <el-input-number v-model="form.cacheSeconds" :min="0" :max="86400" controls-position="right" style="width:100%" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="状态">
              <el-select v-model="form.status" style="width:100%">
                <el-option label="草稿" :value="0" />
                <el-option label="已发布" :value="1" />
                <el-option label="已下线" :value="2" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="节点ID">
              <el-input-number v-model="form.nodeId" :min="0" controls-position="right" style="width:100%" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="参数定义">
              <el-input v-model="form.paramsJson" type="textarea" :rows="3" class="code-area"
                placeholder='JSON 数组, 如 [{"name":"sid","type":"number","desc":"专题ID"}]' />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="数据表达式">
              <el-input v-model="form.dataExpression" placeholder="旧 v2 dataExpression(保留兼容, 可空)" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="统计上报地址">
              <el-input v-model="form.statisticsUrl" placeholder="旧 v2 statisticsUrl(可空)" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="页面描述">
              <el-input v-model="form.description" type="textarea" :rows="2" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import {
  pagePage, pageCreate, pageUpdate, pageRemove, pagePublish, pageOffline, pageEvict,
  tplPage
} from '@/api/publish'
import { scriptDefPage } from '@/api/script'

// 阶段8 页面管理 开发者: licx 2026-12
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: undefined as number | undefined, source: '' })

const tplOptions = ref<any[]>([])
const scriptOptions = ref<any[]>([])

const loadList = async () => {
  loading.value = true
  try {
    const res: any = await pagePage(query)
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  query.keyword = ''
  query.status = undefined
  query.source = ''
  query.pageNum = 1
  loadList()
}
const loadOptions = async () => {
  try {
    const [t, s]: any[] = await Promise.all([
      tplPage({ pageNum: 1, pageSize: 200 }),
      scriptDefPage({ pageNum: 1, pageSize: 200 })
    ])
    tplOptions.value = t.data?.records || []
    scriptOptions.value = s.data?.records || []
  } catch { /* 下拉加载失败不阻塞 */ }
}
const tplName = (id: any) => tplOptions.value.find((t) => String(t.id) === String(id))?.templateName || (id ? `#${id}` : '—')

const statusText = (s: number) => ({ 0: '草稿', 1: '已发布', 2: '已下线' } as Record<number, string>)[s] || '未知'
const statusType = (s: number) => ({ 0: 'info', 1: 'success', 2: 'danger' } as Record<number, string>)[s] || 'info'
const sourceText = (s: string) => ({ manual: '手工', legacy_v1: '旧v1', legacy_v2: '旧v2' } as Record<string, string>)[s] || s
const sourceType = (s: string) => ({ manual: 'primary', legacy_v1: 'warning', legacy_v2: 'success' } as Record<string, string>)[s] || 'info'

// ---------- 编辑 ----------
const editVisible = ref(false)
const saving = ref(false)
const form = reactive<any>({})
const openCreate = () => {
  Object.assign(form, {
    id: null, pageCode: '', pageName: '', pageUrl: '', domain: '', nodeId: null,
    templateId: null, dataScriptId: null, cacheSeconds: 0, status: 0,
    paramsJson: '', dataExpression: '', statisticsUrl: '', description: ''
  })
  editVisible.value = true
}
const openEdit = (row: any) => {
  Object.assign(form, JSON.parse(JSON.stringify(row)))
  editVisible.value = true
}
const onEditClosed = () => Object.keys(form).forEach((k) => delete form[k])
const onSave = async () => {
  if (!form.pageCode || !form.pageName || !form.templateId) {
    ElMessage.warning('请填写页面编码、名称并选择绑定模板')
    return
  }
  saving.value = true
  try {
    if (form.id) {
      await pageUpdate(form)
      ElMessage.success('页面已更新')
    } else {
      await pageCreate(form)
      ElMessage.success('页面已创建(草稿)')
    }
    editVisible.value = false
    loadList()
  } finally {
    saving.value = false
  }
}
const onRemove = async (row: any) => {
  await ElMessageBox.confirm(`确认删除页面「${row.pageName}」? 删除后前台将无法访问。`, '删除确认', { type: 'warning' })
  await pageRemove(row.id)
  ElMessage.success('已删除')
  loadList()
}

// ---------- 发布/下线/缓存/预览 ----------
const onPublish = async (row: any) => {
  await pagePublish(row.id)
  ElMessage.success(`页面「${row.pageName}」已发布`)
  loadList()
}
const onOffline = async (row: any) => {
  await ElMessageBox.confirm(`确认下线页面「${row.pageName}」? 下线后匿名访问将返回 404。`, '下线确认', { type: 'warning' })
  await pageOffline(row.id)
  ElMessage.success('已下线')
  loadList()
}
const onEvict = async (row: any) => {
  const res: any = await pageEvict(row.id)
  ElMessage.success(`已失效缓存 ${res.data ?? 0} 条`)
}
const onPreview = (row: any) => {
  window.open(`/p/${row.pageCode}`, '_blank')
}

onMounted(() => {
  loadList()
  loadOptions()
})
</script>

<style scoped>
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.code-area :deep(textarea) { font-family: 'JetBrains Mono', Menlo, Consolas, monospace; font-size: 12.5px; }
</style>
