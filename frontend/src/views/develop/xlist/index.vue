<template>
  <div class="xlist-design-page">
    <el-card shadow="never" class="toolbar-card">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-select v-model="filterFormId" placeholder="按表单筛选" clearable filterable style="width: 260px" @change="loadList">
            <el-option v-for="f in forms" :key="f.id" :label="f.formName + ' (' + f.formCode + ')'" :value="f.id" />
          </el-select>
          <el-input v-model="keyword" placeholder="列表名称关键字" clearable style="width: 220px" @keyup.enter="loadList" />
          <el-button type="primary" @click="loadList">查询</el-button>
        </div>
        <div class="toolbar-right">
          <el-button type="success" @click="openCreate">新建列表视图</el-button>
        </div>
      </div>
    </el-card>

    <el-card shadow="never" class="table-card">
      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column prop="listName" label="列表名称" min-width="180" show-overflow-tooltip />
        <el-table-column label="所属表单" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ formNameMap[row.formId] || row.formId }}</template>
        </el-table-column>
        <el-table-column label="数据源" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="sourceTagType(row.sourceType)" size="small">{{ sourceLabel(row.sourceType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="version" label="版本" width="80" align="center" />
        <el-table-column prop="updateTime" label="更新时间" width="170" />
        <el-table-column label="操作" width="320" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">设计</el-button>
            <el-button link type="success" size="small" @click="preview(row)">预览</el-button>
            <el-button link type="warning" size="small" @click="openVersions(row)">历史</el-button>
            <el-button link type="primary" size="small" @click="copy(row)">复制</el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, sizes, prev, pager, next" :total="total"
          v-model:current-page="pageNum" v-model:page-size="pageSize" :page-sizes="[10, 20, 50]"
          @current-change="loadList" @size-change="loadList" />
      </div>
    </el-card>

    <!-- 设计抽屉 -->
    <el-drawer v-model="designVisible" :title="editingId ? '设计列表视图' : '新建列表视图'" size="78%" destroy-on-close>
      <div class="design-body">
        <el-tabs v-model="activeTab" type="border-card">
          <!-- 基础配置 -->
          <el-tab-pane label="基础配置" name="base">
            <el-form label-width="130px" class="design-form">
              <el-form-item label="所属表单" required>
                <el-select v-model="formId" filterable :disabled="!!editingId" placeholder="选择表单定义" style="width: 420px">
                  <el-option v-for="f in forms" :key="f.id" :label="f.formName + ' (' + f.formCode + ')'" :value="f.id" />
                </el-select>
              </el-form-item>
              <el-form-item label="列表名称" required>
                <el-input v-model="cfg.txtTitle" style="width: 420px" placeholder="对应旧 txtTitle" />
              </el-form-item>
              <el-form-item label="数据源类型">
                <el-radio-group v-model="cfg.sourceType" @change="onSourceChange">
                  <el-radio-button value="default">默认数据源(表单数据)</el-radio-button>
                  <el-radio-button value="sql">自定义SQL</el-radio-button>
                  <el-radio-button value="url">自定义URL</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item v-if="cfg.sourceType === 'sql'" label="自定义SQL">
                <el-input v-model="cfg.sql" type="textarea" :rows="4" style="width: 640px"
                  placeholder="仅允许 SELECT, 不允许 order by / limit, 由服务端统一注入排序分页" />
              </el-form-item>
              <el-form-item v-if="cfg.sourceType === 'url'" label="数据源地址">
                <el-input v-model="cfg.url" style="width: 640px" placeholder="http(s):// 外部 JSON 数据源, 支持数组或 rows/data/records/list/items 包裹" />
              </el-form-item>
              <el-form-item label="默认排序">
                <el-input v-model="defaultSortText" style="width: 420px" placeholder='{"field":"id","order":"desc"}' />
              </el-form-item>
              <el-form-item label="需要的字段">
                <el-input v-model="cfg.neededFields" style="width: 420px" placeholder="逗号分隔, 如 id,title,area" />
              </el-form-item>
              <el-form-item label="每页记录数">
                <el-switch v-model="cfg.autoPagesize" active-text="自适应" inactive-text="固定" />
                <el-input-number v-if="!cfg.autoPagesize" v-model="cfg.pagesize" :min="1" :max="500" style="margin-left: 12px" />
              </el-form-item>
              <el-form-item label="显示序号栏">
                <el-switch v-model="cfg.chkDisplayNumberer" />
              </el-form-item>
              <el-form-item label="显示复选框栏">
                <el-switch v-model="cfg.chkDisplayCheckbox" />
              </el-form-item>
            </el-form>
          </el-tab-pane>

          <!-- 列配置 -->
          <el-tab-pane label="列表项配置" name="columns">
            <div class="tab-toolbar">
              <el-button type="primary" size="small" @click="addColumn">添加列</el-button>
              <span class="tip">列顺序即展示顺序; isView 取消勾选表示隐藏列</span>
            </div>
            <el-table :data="cfg.columns" border size="small">
              <el-table-column label="列名(title)" width="160">
                <template #default="{ row }"><el-input v-model="row.title" size="small" /></template>
              </el-table-column>
              <el-table-column label="字段(field)" width="160">
                <template #default="{ row }"><el-input v-model="row.field" size="small" placeholder="数据字段名" /></template>
              </el-table-column>
              <el-table-column label="列模板(tpl)" min-width="180">
                <template #default="{ row }"><el-input v-model="row.tpl" type="textarea" :rows="1" size="small" /></template>
              </el-table-column>
              <el-table-column label="宽度" width="100">
                <template #default="{ row }"><el-input-number v-model="row.width" :min="40" :max="1200" size="small" controls-position="right" style="width: 90px" /></template>
              </el-table-column>
              <el-table-column label="对齐" width="110">
                <template #default="{ row }">
                  <el-select v-model="row.align" size="small">
                    <el-option label="左" value="left" /><el-option label="中" value="center" /><el-option label="右" value="right" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="显示" width="80" align="center">
                <template #default="{ row }"><el-switch v-model="row.isView" /></template>
              </el-table-column>
              <el-table-column label="操作" width="80" align="center">
                <template #default="{ $index }"><el-button link type="danger" size="small" @click="cfg.columns.splice($index, 1)">删</el-button></template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 搜索配置 -->
          <el-tab-pane label="搜索配置" name="search">
            <div class="tab-toolbar">
              <el-button type="primary" size="small" @click="addSearch">添加搜索项</el-button>
              <span class="tip">default/sql 用 search(数据库搜索); url 数据源用 searchSvr(搜索服务)</span>
            </div>
            <el-table :data="cfg.search" border size="small">
              <el-table-column label="字段" width="150">
                <template #default="{ row }"><el-input v-model="row.field" size="small" /></template>
              </el-table-column>
              <el-table-column label="标题" width="150">
                <template #default="{ row }"><el-input v-model="row.title" size="small" /></template>
              </el-table-column>
              <el-table-column label="运算符" width="130">
                <template #default="{ row }">
                  <el-select v-model="row.op" size="small">
                    <el-option v-for="op in ops" :key="op" :label="op" :value="op" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="控件" width="130">
                <template #default="{ row }">
                  <el-select v-model="row.ctrl" size="small">
                    <el-option label="文本" value="text" /><el-option label="下拉" value="select" /><el-option label="日期" value="date" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="数据源类型" width="130">
                <template #default="{ row }">
                  <el-select v-model="row.dataSourceType" size="small" clearable>
                    <el-option label="默认" value="" /><el-option label="json" value="json" /><el-option label="sql" value="sql" /><el-option label="url" value="url" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="启用" width="80" align="center">
                <template #default="{ row }"><el-switch v-model="row.enable" /></template>
              </el-table-column>
              <el-table-column label="操作" width="80" align="center">
                <template #default="{ $index }"><el-button link type="danger" size="small" @click="cfg.search.splice($index, 1)">删</el-button></template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 自定义按钮 -->
          <el-tab-pane label="自定义按钮" name="buttons">
            <div class="tab-toolbar">
              <el-button type="primary" size="small" @click="addButton">添加按钮</el-button>
              <span class="tip">按钮脚本(script)随配置保存, 运行时由服务端脚本引擎/自定义动作承接</span>
            </div>
            <el-table :data="cfg.buttons.ext" border size="small">
              <el-table-column label="排序" width="90">
                <template #default="{ row }"><el-input-number v-model="row.order" :min="1" size="small" controls-position="right" style="width: 80px" /></template>
              </el-table-column>
              <el-table-column label="按钮文本" width="160">
                <template #default="{ row }"><el-input v-model="row.text" size="small" /></template>
              </el-table-column>
              <el-table-column label="图标Cls" width="140">
                <template #default="{ row }"><el-input v-model="row.iconCls" size="small" /></template>
              </el-table-column>
              <el-table-column label="服务端脚本" min-width="220">
                <template #default="{ row }"><el-input v-model="row.script" type="textarea" :rows="1" size="small" placeholder="可选" /></template>
              </el-table-column>
              <el-table-column label="右键菜单" width="100" align="center">
                <template #default="{ row }"><el-switch v-model="row.isMenuItem" /></template>
              </el-table-column>
              <el-table-column label="操作" width="80" align="center">
                <template #default="{ $index }"><el-button link type="danger" size="small" @click="cfg.buttons.ext.splice($index, 1)">删</el-button></template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 高级配置 -->
          <el-tab-pane label="高级/脚本" name="advanced">
            <el-form label-width="170px" class="design-form">
              <el-form-item label="服务端脚本注入(serverInject)">
                <el-input v-model="cfg.serverInject" type="textarea" :rows="8" style="width: 720px"
                  placeholder="function(data,ids,nodeId,formId,listId){ data.forEach(function(r){ r._tag='x'; }); }" />
              </el-form-item>
              <el-form-item label="数据加载后注入JS">
                <el-input v-model="cfg.aferDataLoadInject" type="textarea" :rows="3" style="width: 720px" />
              </el-form-item>
              <el-form-item label="</head>前注入">
                <el-input v-model="cfg.headInject" type="textarea" :rows="2" style="width: 720px" />
              </el-form-item>
              <el-form-item label="Ext.onReady注入JS">
                <el-input v-model="cfg.extOnReadyJs" type="textarea" :rows="2" style="width: 720px" />
              </el-form-item>
              <el-form-item label="</body>前注入">
                <el-input v-model="cfg.bodyInject" type="textarea" :rows="2" style="width: 720px" />
              </el-form-item>
              <el-form-item label="自定义模板(myTemplate)">
                <el-input v-model="cfg.myTemplate" type="textarea" :rows="4" style="width: 720px" placeholder="留空使用内置列表模板" />
              </el-form-item>
            </el-form>
          </el-tab-pane>
        </el-tabs>
      </div>
      <template #footer>
        <div class="drawer-footer">
          <el-button @click="jsonDialog = true">JSON 导入/导出</el-button>
          <el-button @click="designVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存(Ctrl+S)</el-button>
        </div>
      </template>
    </el-drawer>

    <!-- JSON 导入导出 -->
    <el-dialog v-model="jsonDialog" title="列表配置 JSON 导入/导出" width="760px">
      <el-input v-model="jsonText" type="textarea" :rows="18" placeholder="粘贴旧系统导出的 config JSON" />
      <template #footer>
        <el-button @click="exportJson">导出当前配置</el-button>
        <el-button @click="jsonDialog = false">关闭</el-button>
        <el-button type="primary" @click="importJson">导入并应用</el-button>
      </template>
    </el-dialog>

    <!-- 历史版本 -->
    <el-drawer v-model="versionVisible" title="历史版本(旧设计器历史记录)" size="520px">
      <el-timeline>
        <el-timeline-item v-for="v in versions" :key="v.id" :timestamp="v.createTime" placement="top">
          <div class="ver-item">
            <span>v{{ v.versionNo }}</span>
            <el-button link type="primary" size="small" @click="rollback(v)">回滚到此版本</el-button>
          </div>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-if="!versions.length" description="暂无版本" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import {
  xlistPage, xlistDetail, xlistCreate, xlistUpdate, xlistDelete,
  xlistCopy, xlistVersions, xlistRollback
} from '@/api/formListConfig'

const router = useRouter()
const loading = ref(false)
const saving = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const keyword = ref('')
const filterFormId = ref<number | string>('')
const forms = ref<any[]>([])
const formNameMap = reactive<Record<string, string>>({})

const designVisible = ref(false)
const activeTab = ref('base')
const editingId = ref<number | string>('')
const formId = ref<number | string>('')
const defaultSortText = ref('')
const cfg = reactive<any>(defaultConfig())

const jsonDialog = ref(false)
const jsonText = ref('')
const versionVisible = ref(false)
const versions = ref<any[]>([])
const currentVersionId = ref<number | string>('')

const ops = ['=', 'like', 'not like', '>', '>=', '<', '<=', '<>']

function defaultConfig() {
  return {
    sourceType: 'default',
    txtTitle: '',
    sql: '',
    url: '',
    defaultSort: { field: 'id', order: 'desc' },
    neededFields: '',
    pagesize: 20,
    autoPagesize: true,
    chkDisplayNumberer: true,
    chkDisplayCheckbox: true,
    columns: [],
    search: [],
    searchSvr: [],
    buttons: { ext: [] },
    serverInject: '',
    headInject: '', bodyInject: '', extOnReadyJs: '', aferDataLoadInject: '', myTemplate: ''
  }
}

function sourceLabel(t: string) {
  return t === 'sql' ? '自定义SQL' : t === 'url' ? '自定义URL' : '默认数据源'
}
function sourceTagType(t: string) {
  return t === 'sql' ? 'warning' : t === 'url' ? 'success' : 'primary'
}

async function loadForms() {
  const res: any = await request.get('/forms/page', { params: { pageNum: 1, pageSize: 500 } })
  forms.value = res.data?.records || []
  forms.value.forEach((f) => { formNameMap[String(f.id)] = f.formName })
}

async function loadList() {
  loading.value = true
  try {
    const res: any = await xlistPage({
      pageNum: pageNum.value, pageSize: pageSize.value,
      formId: filterFormId.value || undefined, keyword: keyword.value || undefined
    })
    list.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}

function resetCfg(data?: any) {
  Object.keys(cfg).forEach((k) => delete (cfg as any)[k])
  Object.assign(cfg, defaultConfig())
  if (data) {
    Object.assign(cfg, data)
    if (!cfg.buttons) cfg.buttons = { ext: [] }
    if (!Array.isArray(cfg.columns)) cfg.columns = []
    if (!Array.isArray(cfg.search)) cfg.search = []
    if (!Array.isArray(cfg.searchSvr)) cfg.searchSvr = []
    if (!Array.isArray(cfg.buttons.ext)) cfg.buttons.ext = []
  }
  defaultSortText.value = cfg.defaultSort ? JSON.stringify(cfg.defaultSort) : ''
}

function openCreate() {
  editingId.value = ''
  formId.value = filterFormId.value || ''
  resetCfg()
  activeTab.value = 'base'
  designVisible.value = true
}

async function openEdit(row: any) {
  editingId.value = row.id
  formId.value = row.formId
  const res: any = await xlistDetail(row.id)
  const detail = res.data
  let parsed: any = {}
  try { parsed = JSON.parse(detail.configJson || '{}') } catch { parsed = {} }
  resetCfg(parsed)
  cfg.txtTitle = parsed.txtTitle || detail.listName
  cfg.sourceType = detail.sourceType || parsed.sourceType || 'default'
  activeTab.value = 'base'
  designVisible.value = true
}

function onSourceChange() {
  // 切换数据源时保留已填字段, 仅提示对应配置位置
}

function addColumn() {
  cfg.columns.push({ title: '', field: '', tpl: '', width: 120, align: 'left', isView: true, isWidthFree: false })
}
function addSearch() {
  cfg.search.push({ field: '', title: '', op: '=', ctrl: 'text', dataSourceType: '', enable: true })
}
function addButton() {
  cfg.buttons.ext.push({ id: '', text: '', iconCls: '', order: cfg.buttons.ext.length + 1, js: '', script: '', afterjs: '', isMenuItem: false })
}

async function save() {
  if (!formId.value) { ElMessage.warning('请选择所属表单'); return }
  if (!cfg.txtTitle) { ElMessage.warning('请填写列表名称'); return }
  if (defaultSortText.value.trim()) {
    try { cfg.defaultSort = JSON.parse(defaultSortText.value) } catch { ElMessage.error('默认排序 JSON 非法'); return }
  }
  saving.value = true
  try {
    const payload = {
      id: editingId.value || undefined,
      formId: formId.value,
      listName: cfg.txtTitle,
      sourceType: cfg.sourceType,
      configJson: JSON.stringify(cfg)
    }
    if (editingId.value) {
      await xlistUpdate(payload)
      ElMessage.success('保存成功, 已写入新版本')
    } else {
      const res: any = await xlistCreate(payload)
      editingId.value = res.data
      ElMessage.success('创建成功')
    }
    designVisible.value = false
    loadList()
  } finally {
    saving.value = false
  }
}

function preview(row: any) {
  router.push({ path: '/runtime/xlist', query: { listId: row.id } })
}

async function copy(row: any) {
  await ElMessageBox.confirm('确认复制列表视图「' + row.listName + '」为 _copy?', '复制确认', { type: 'warning' })
  await xlistCopy(row.id)
  ElMessage.success('复制成功')
  loadList()
}

async function remove(row: any) {
  await ElMessageBox.confirm('确认删除列表视图「' + row.listName + '」? 历史版本保留审计。', '删除确认', { type: 'warning' })
  await xlistDelete(row.id)
  ElMessage.success('已删除')
  loadList()
}

async function openVersions(row: any) {
  currentVersionId.value = row.id
  const res: any = await xlistVersions(row.id)
  versions.value = res.data || []
  versionVisible.value = true
}

async function rollback(v: any) {
  await ElMessageBox.confirm('确认回滚到 v' + v.versionNo + '? 将生成一条新版本, 不覆盖历史。', '回滚确认', { type: 'warning' })
  await xlistRollback(currentVersionId.value, v.id)
  ElMessage.success('回滚成功')
  versionVisible.value = false
  loadList()
}

function exportJson() {
  jsonText.value = JSON.stringify(cfg, null, 2)
}
function importJson() {
  try {
    const parsed = JSON.parse(jsonText.value)
    resetCfg(parsed)
    ElMessage.success('已导入, 点击保存生效')
  } catch (e: any) {
    ElMessage.error('JSON 格式有误: ' + e.message)
  }
}

onMounted(() => { loadForms(); loadList() })
</script>

<style scoped>
.xlist-design-page { padding: 16px; }
.toolbar-card { margin-bottom: 12px; }
.toolbar { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px; }
.toolbar-left { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
.design-body { padding: 0 16px; }
.design-form { max-width: 900px; }
.tab-toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; }
.tip { color: #909399; font-size: 12px; }
.drawer-footer { display: flex; justify-content: flex-end; gap: 8px; }
.ver-item { display: flex; justify-content: space-between; align-items: center; }
</style>
