<template>
  <div class="publish-template-page">
    <el-card shadow="never" class="glass-card">
      <div class="toolbar">
        <el-input v-model="query.keyword" placeholder="模板名称 / 编码" clearable style="width:240px" @keyup.enter="loadList" />
        <el-select v-model="query.templateType" placeholder="模板类型" clearable style="width:140px">
          <el-option label="页面模板 page" value="page" />
          <el-option label="片段 block" value="block" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
        <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
        <div style="flex:1"></div>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建模板</el-button>
      </div>

      <el-table :data="list" v-loading="loading" stripe style="margin-top:14px">
        <el-table-column prop="templateCode" label="模板编码" width="190" show-overflow-tooltip />
        <el-table-column prop="templateName" label="模板名称" min-width="170" show-overflow-tooltip />
        <el-table-column label="类型" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.templateType === 'block' ? 'warning' : 'success'" size="small">
              {{ row.templateType === 'block' ? '片段' : '页面' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">{{ row.status === 1 ? '启用' : '草稿' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="170" />
        <el-table-column label="操作" width="290" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="success" @click="openPreview(row)">预览</el-button>
            <el-button link type="warning" @click="openVersions(row)">版本</el-button>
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

    <!-- 新建/编辑模板 -->
    <el-dialog v-model="editVisible" :title="form.id ? '编辑模板' : '新建模板'" width="880px" @closed="onEditClosed">
      <el-form :model="form" label-width="92px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="模板编码" required>
              <el-input v-model="form.templateCode" :disabled="!!form.id" placeholder="如 home_index / article_detail" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="模板名称" required>
              <el-input v-model="form.templateName" placeholder="便于识别的名称" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="类型">
              <el-select v-model="form.templateType" style="width:100%">
                <el-option label="页面模板 page" value="page" />
                <el-option label="片段 block" value="block" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="状态">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="草稿" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="节点ID">
              <el-input-number v-model="form.nodeId" :min="0" controls-position="right" style="width:100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="模板用途/对应旧模板说明" />
        </el-form-item>
        <el-form-item label="模板内容" required>
          <el-input v-model="form.content" type="textarea" :rows="18" class="code-area"
            :placeholder="contentPlaceholder" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存并生成版本</el-button>
      </template>
    </el-dialog>

    <!-- 在线预览 -->
    <el-drawer v-model="previewVisible" title="模板在线预览(FreeMarker 渲染)" size="76%">
      <div class="preview-wrap">
        <div class="preview-left">
          <div class="panel-title">测试数据 JSON</div>
          <el-input v-model="previewDataText" type="textarea" :rows="9" class="code-area" />
          <el-button type="primary" :loading="previewing" style="margin-top:10px" @click="onPreview">渲染预览</el-button>
          <div class="panel-title" style="margin-top:18px">模板源码</div>
          <el-input :model-value="previewTemplateContent" type="textarea" :rows="13" class="code-area" readonly />
        </div>
        <div class="preview-right">
          <div class="panel-title">渲染结果(HTML)</div>
          <iframe :srcdoc="previewHtml" class="preview-frame" title="渲染结果" />
        </div>
      </div>
    </el-drawer>

    <!-- 版本历史 -->
    <el-drawer v-model="versionVisible" title="模板版本历史" size="48%">
      <el-timeline v-if="versions.length">
        <el-timeline-item v-for="v in versions" :key="v.id" :timestamp="v.createTime"
          :type="v.versionNo === currentVersion ? 'success' : 'primary'">
          <div class="ver-head">
            <b>v{{ v.versionNo }}</b>
            <el-tag v-if="v.versionNo === currentVersion" size="small" type="success">当前版本</el-tag>
            <el-button link type="warning" size="small" style="margin-left:auto" @click="onRollback(v)">回滚到此版本</el-button>
          </div>
          <div class="ver-note">{{ v.changeNote || '无变更说明' }}</div>
          <pre class="ver-content">{{ v.content }}</pre>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-else description="暂无版本快照" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import {
  tplPage, tplCreate, tplUpdate, tplRemove, tplVersions, tplRollback, tplPreview
} from '@/api/publish'

// 阶段8 模板管理 开发者: licx 2026-12
// placeholder 含 FreeMarker/HTML 标签, 放 JS 常量避免 Vue 模板属性把 </h1> 误判为标签
const contentPlaceholder = 'FreeMarker 模板, 例如:\n<h1>${env.pageName}</h1>\n<#list contentList as c><a href="/p/article_${c.id}">${c.title}</a></#list>'
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', templateType: '' })

const loadList = async () => {
  loading.value = true
  try {
    const res: any = await tplPage(query)
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  query.keyword = ''
  query.templateType = ''
  query.pageNum = 1
  loadList()
}

// ---------- 新建/编辑 ----------
const editVisible = ref(false)
const saving = ref(false)
const form = reactive<any>({})
const openCreate = () => {
  Object.assign(form, { id: null, templateCode: '', templateName: '', templateType: 'page', nodeId: null, status: 0, remark: '', content: '' })
  editVisible.value = true
}
const openEdit = (row: any) => {
  Object.assign(form, JSON.parse(JSON.stringify(row)))
  editVisible.value = true
}
const onEditClosed = () => {
  Object.keys(form).forEach((k) => delete form[k])
}
const onSave = async () => {
  if (!form.templateCode || !form.templateName || !form.content) {
    ElMessage.warning('请填写模板编码、名称与模板内容')
    return
  }
  saving.value = true
  try {
    if (form.id) {
      await tplUpdate(form)
      ElMessage.success('模板已更新并生成新版本')
    } else {
      await tplCreate(form)
      ElMessage.success('模板已创建并生成 v1 快照')
    }
    editVisible.value = false
    loadList()
  } finally {
    saving.value = false
  }
}
const onRemove = async (row: any) => {
  await ElMessageBox.confirm(`确认删除模板「${row.templateName}」? 已绑定该模板的页面将无法渲染。`, '删除确认', { type: 'warning' })
  await tplRemove(row.id)
  ElMessage.success('已删除')
  loadList()
}

// ---------- 在线预览 ----------
const previewVisible = ref(false)
const previewing = ref(false)
const previewTemplateContent = ref('')
const previewDataText = ref('{\n  "title": "示例标题",\n  "contentList": [\n    { "id": "1", "title": "内容一", "summary": "摘要一" },\n    { "id": "2", "title": "内容二", "summary": "摘要二" }\n  ]\n}')
const previewHtml = ref('')
const openPreview = (row: any) => {
  previewTemplateContent.value = row.content || ''
  previewHtml.value = ''
  previewVisible.value = true
  // 打开抽屉即自动渲染一次, 让用户直接看到效果(失败时 onPreview 内部会弹错误提示)
  onPreview()
}
const onPreview = async () => {
  let data: Record<string, unknown> = {}
  try {
    data = previewDataText.value ? JSON.parse(previewDataText.value) : {}
  } catch {
    ElMessage.error('测试数据不是合法 JSON')
    return
  }
  previewing.value = true
  try {
    const res: any = await tplPreview(previewTemplateContent.value, data)
    previewHtml.value = res.data || ''
    ElMessage.success('渲染成功')
  } finally {
    previewing.value = false
  }
}

// ---------- 版本 ----------
const versionVisible = ref(false)
const versions = ref<any[]>([])
const currentVersion = ref(0)
const versionTplId = ref<string | number>('')
const openVersions = async (row: any) => {
  versionTplId.value = row.id
  const res: any = await tplVersions(row.id)
  versions.value = res.data || []
  currentVersion.value = versions.value.length ? versions.value[0].versionNo : 0
  versionVisible.value = true
}
const onRollback = async (v: any) => {
  await ElMessageBox.confirm(`确认回滚到 v${v.versionNo}? 回滚会把该版本内容复制为最新版本。`, '版本回滚', { type: 'warning' })
  const res: any = await tplRollback(versionTplId.value, v.versionNo, '后台手动回滚')
  ElMessage.success(`已回滚, 新版本号 v${res.data}`)
  versionVisible.value = false
  loadList()
}

onMounted(loadList)
</script>

<style scoped>
.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.code-area :deep(textarea) { font-family: 'JetBrains Mono', Menlo, Consolas, monospace; font-size: 12.5px; line-height: 1.6; }
.preview-wrap { display: flex; gap: 16px; height: calc(100vh - 150px); }
.preview-left { width: 400px; display: flex; flex-direction: column; overflow-y: auto; padding-right: 4px; }
.preview-right { flex: 1; display: flex; flex-direction: column; min-width: 0; }
.panel-title { font-weight: 600; font-size: 13px; color: #1e293b; margin-bottom: 8px; }
.preview-frame { flex: 1; width: 100%; border: 1px solid #e2e8f0; border-radius: 10px; background: #fff; }
.ver-head { display: flex; align-items: center; gap: 10px; }
.ver-note { color: #64748b; font-size: 12.5px; margin: 4px 0 8px; }
.ver-content { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 10px; max-height: 140px; overflow: auto; font-size: 12px; white-space: pre-wrap; word-break: break-all; margin: 0; }
</style>
