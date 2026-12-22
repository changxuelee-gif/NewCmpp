<template>
  <div class="resource-page">
    <!-- 顶部统计卡 -->
    <el-row :gutter="14" class="stat-row">
      <el-col :span="6">
        <div class="stat-card stat-blue">
          <div class="stat-icon"><el-icon><Document /></el-icon></div>
          <div class="stat-body">
            <div class="stat-label">文件总数</div>
            <div class="stat-value">{{ stats.fileCount ?? 0 }}</div>
          </div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-cyan">
          <div class="stat-icon"><el-icon><Files /></el-icon></div>
          <div class="stat-body">
            <div class="stat-label">存储总大小</div>
            <div class="stat-value">{{ formatSize(stats.totalSize) }}</div>
          </div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-violet">
          <div class="stat-icon"><el-icon><FolderOpened /></el-icon></div>
          <div class="stat-body">
            <div class="stat-label">文件夹数</div>
            <div class="stat-value">{{ stats.folderCount ?? 0 }}</div>
          </div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card stat-amber">
          <div class="stat-icon"><el-icon><Upload /></el-icon></div>
          <div class="stat-body">
            <div class="stat-label">旧库迁移文件</div>
            <div class="stat-value">{{ stats.legacyCount ?? 0 }}</div>
          </div>
        </div>
      </el-col>
    </el-row>

    <el-row :gutter="14">
      <!-- 左侧文件夹树 -->
      <el-col :span="6">
        <el-card class="folder-card" shadow="never">
          <div class="folder-head">
            <span class="folder-title"><el-icon><FolderOpened /></el-icon> 文件夹</span>
            <el-button type="primary" link :icon="Plus" @click="openCreateFolder(null)">新建</el-button>
          </div>
          <div class="all-files" :class="{ active: !query.folderId }" @click="selectAll">
            <el-icon><Files /></el-icon><span>全部资源</span>
          </div>
          <el-tree
            ref="treeRef"
            :data="treeData"
            :props="treeProps"
            node-key="id"
            highlight-current
            :expand-on-click-node="false"
            default-expand-all
            @node-click="onFolderClick"
          >
            <template #default="{ data }">
              <span class="tree-node">
                <el-icon class="tree-folder-icon"><Folder /></el-icon>
                <span class="tree-label" :title="data.folderName">{{ data.folderName }}</span>
                <span class="tree-ops" @click.stop>
                  <el-tooltip content="新建子文件夹" placement="top">
                    <el-icon class="op-icon" @click="openCreateFolder(data)"><Plus /></el-icon>
                  </el-tooltip>
                  <el-tooltip content="重命名/移动" placement="top">
                    <el-icon class="op-icon" @click="openRenameFolder(data)"><Edit /></el-icon>
                  </el-tooltip>
                  <el-tooltip content="递归删除" placement="top">
                    <el-icon class="op-icon op-danger" @click="onDeleteFolder(data)"><Delete /></el-icon>
                  </el-tooltip>
                </span>
              </span>
            </template>
          </el-tree>
        </el-card>
      </el-col>

      <!-- 右侧文件区 -->
      <el-col :span="18">
        <el-card class="file-card" shadow="never">
          <div class="toolbar">
            <el-select v-model="query.nodeId" placeholder="全部节点" clearable style="width: 150px" @change="loadAll">
              <el-option v-for="n in nodes" :key="n.id" :label="n.nodeName || n.name || n.nodeCode || ('节点#' + n.id)" :value="n.id" />
            </el-select>
            <el-input v-model="query.keyword" placeholder="搜索文件名 / 描述" clearable style="width: 220px" @keyup.enter="onSearch" @clear="onSearch" />
            <el-select v-model="query.source" placeholder="全部来源" clearable style="width: 130px" @change="onSearch">
              <el-option label="本地上传" value="local" />
              <el-option label="旧库迁移" value="legacy" />
            </el-select>
            <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
            <div class="toolbar-spacer"></div>
            <el-upload
              :action="uploadUrl"
              :headers="uploadHeaders"
              :data="uploadData"
              name="file"
              multiple
              :show-file-list="false"
              :on-success="onUploadSuccess"
              :on-error="onUploadError"
            >
              <el-button type="primary" :icon="Upload">上传文件</el-button>
            </el-upload>
            <el-button :icon="FolderAdd" @click="openCreateFolder(null)">新建文件夹</el-button>
          </div>

          <div class="crumb">
            <el-icon><Location /></el-icon>
            当前位置：<b>{{ currentFolderName }}</b>
            <span class="crumb-tip">（上传文件将归入当前文件夹）</span>
          </div>

          <el-table :data="files" v-loading="loading" stripe size="default" class="file-table">
            <el-table-column label="名称" min-width="240" show-overflow-tooltip>
              <template #default="{ row }">
                <el-icon class="file-icon"><Document /></el-icon>
                <a v-if="row.fileUrl" :href="row.fileUrl" target="_blank" class="file-name" @click.stop>{{ row.originalName || row.fileName }}</a>
                <a v-else-if="row.distributionAddress" :href="row.distributionAddress" target="_blank" class="file-name" @click.stop>{{ row.originalName || row.fileName }}</a>
                <span v-else class="file-name">{{ row.originalName || row.fileName }}</span>
                <el-tag v-if="row.oldId" size="small" type="warning" effect="plain" class="legacy-tag">旧库</el-tag>
                <el-tag v-if="row.storageType === 'local'" size="small" type="success" effect="plain" class="legacy-tag">本地</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="大小" width="88">
              <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
            </el-table-column>
            <el-table-column label="类型" width="72">
              <template #default="{ row }">{{ row.fileType || extOf(row.fileName) || '-' }}</template>
            </el-table-column>
            <el-table-column label="所属文件夹" width="120" show-overflow-tooltip>
              <template #default="{ row }">{{ folderNameOf(row.folderId) }}</template>
            </el-table-column>
            <el-table-column label="作者" width="92" show-overflow-tooltip>
              <template #default="{ row }">{{ authorText(row.author) }}</template>
            </el-table-column>
            <el-table-column label="创建时间" width="150">
              <template #default="{ row }">{{ row.createTime || '-' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="232">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="onDownload(row)">下载</el-button>
                <el-button link type="primary" size="small" @click="openContent(row)">编辑</el-button>
                <el-button link type="primary" size="small" @click="openMeta(row)">重命名/移动</el-button>
                <el-button link type="danger" size="small" @click="onDeleteFile(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pager">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="total"
              v-model:current-page="query.pageNum"
              v-model:page-size="query.pageSize"
              :page-sizes="[10, 20, 50]"
              @current-change="loadFiles"
              @size-change="loadFiles"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 新建 / 重命名 / 移动 文件夹 -->
    <el-dialog v-model="folderDlg.visible" :title="folderDlg.isEdit ? '重命名 / 移动文件夹' : '新建文件夹'" width="440px">
      <el-form label-width="88px">
        <el-form-item label="文件夹名称" required>
          <el-input v-model="folderDlg.folderName" placeholder="请输入文件夹名称" maxlength="128" />
        </el-form-item>
        <el-form-item label="父文件夹">
          <el-tree-select
            v-model="folderDlg.parentId"
            :data="metaTreeData"
            :props="treeProps"
            node-key="id"
            check-strictly
            :render-after-expand="false"
            placeholder="根目录"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="folderDlg.visible = false">取消</el-button>
        <el-button type="primary" @click="saveFolder">保存</el-button>
      </template>
    </el-dialog>

    <!-- 文件重命名 / 描述 / 移动 -->
    <el-dialog v-model="metaDlg.visible" title="重命名 / 移动文件" width="500px">
      <el-form label-width="92px">
        <el-form-item label="文件名">
          <el-input v-model="metaDlg.originalName" placeholder="文件显示名称" />
        </el-form-item>
        <el-form-item label="文件描述">
          <el-input v-model="metaDlg.fileDesc" type="textarea" :rows="2" maxlength="300" show-word-limit placeholder="文件说明(对应旧 fileDesc)" />
        </el-form-item>
        <el-form-item label="移动到">
          <el-tree-select
            v-model="metaDlg.folderId"
            :data="metaTreeData"
            :props="treeProps"
            node-key="id"
            check-strictly
            :render-after-expand="false"
            placeholder="未分类(根目录)"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="metaDlg.visible = false">取消</el-button>
        <el-button type="primary" @click="saveMeta">保存</el-button>
      </template>
    </el-dialog>

    <!-- 在线文本编辑 -->
    <el-dialog v-model="contentDlg.visible" :title="'在线编辑 - ' + contentDlg.name" width="760px" top="6vh" destroy-on-close>
      <el-input v-model="contentDlg.content" type="textarea" :rows="20" spellcheck="false" placeholder="仅支持本地存储的文本资源(js/css/html/txt/json 等)" />
      <template #footer>
        <el-button @click="contentDlg.visible = false">取消</el-button>
        <el-button type="primary" :loading="contentDlg.saving" @click="saveContent">保存内容</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Document, Files, FolderOpened, Upload, Plus, Search, FolderAdd, Folder, Edit, Delete, Location
} from '@element-plus/icons-vue'
import {
  resourcePageApi, resourceStatsApi, resourceUpdateApi, resourceDeleteApi,
  resourceContentApi, resourceSaveContentApi,
  folderListApi, folderCreateApi, folderUpdateApi, folderDeleteApi
} from '@/api/resource'
import { nodeList, userPage } from '@/api/system'

// 阶段9b-2 资源库管理页 (licx 2026-12)
const loading = ref(false)
const files = ref<any[]>([])
const total = ref(0)
const nodes = ref<any[]>([])
const folderList = ref<any[]>([])
const folderMap = ref<Record<string, any>>({})
const treeData = ref<any[]>([])
const treeProps = { label: 'folderName', children: 'children' }

const stats = reactive<Record<string, number>>({ fileCount: 0, totalSize: 0, folderCount: 0, legacyCount: 0 })

const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', folderId: null as number | string | null, nodeId: null as number | string | null, source: '' })

// 上传地址与鉴权头(el-upload 不走 axios 拦截器, 需显式携带)
const uploadUrl = '/api/v1/resources/upload'
const uploadHeaders = computed(() => ({ Authorization: 'Bearer ' + (localStorage.getItem('cmpp_token') || '') }))
const uploadData = computed(() => ({ folderId: query.folderId || '', nodeId: query.nodeId || '' }))

const currentFolderName = computed(() => {
  if (!query.folderId) return '全部资源'
  return folderMap.value[String(query.folderId)]?.folderName || '当前文件夹'
})

// 移动/新建对话框使用的树: 顶部补一个"未分类(根目录)"虚拟节点 id=0
const metaTreeData = computed(() => [{ id: '0', folderName: '未分类(根目录)', children: [] }, ...treeData.value])

// ---------- 数据加载 ----------
const loadNodes = async () => {
  try {
    const res: any = await nodeList()
    nodes.value = res.data || []
  } catch { /* 节点下拉失败不阻塞 */ }
}

// 作者列: 旧迁移数据 author 为文本(张增才/李昌雪), 新上传 author 为登录用户雪花ID, 需映射昵称
const userMap = ref<Record<string, { cnName?: string; username?: string }>>({})
const loadUsers = async () => {
  try {
    const res: any = await userPage({ pageNum: 1, pageSize: 200 })
    ;(res.data?.records || []).forEach((u: any) => {
      userMap.value[String(u.id)] = { cnName: u.cnName, username: u.username }
    })
  } catch { /* 用户列表失败不阻塞 */ }
}
const authorText = (author?: string) => {
  if (!author) return '-'
  const u = userMap.value[String(author)]
  return u ? u.cnName || u.username || author : author
}

const buildTree = (list: any[]) => {
  const map: Record<string, any> = {}
  const roots: any[] = []
  list.forEach((f) => { f.children = []; map[String(f.id)] = f })
  list.forEach((f) => {
    const pid = f.parentId ? String(f.parentId) : '0'
    if (pid !== '0' && map[pid]) map[pid].children.push(f)
    else roots.push(f)
  })
  return roots
}

const loadFolders = async () => {
  const res: any = await folderListApi(query.nodeId || undefined)
  const list = res.data || []
  folderList.value = list
  folderMap.value = {}
  list.forEach((f: any) => { folderMap.value[String(f.id)] = f })
  treeData.value = buildTree(list)
}

const loadFiles = async () => {
  loading.value = true
  try {
    const res: any = await resourcePageApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      folderId: query.folderId || undefined,
      nodeId: query.nodeId || undefined,
      source: query.source || undefined
    })
    files.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}

const loadStats = async () => {
  try {
    const res: any = await resourceStatsApi()
    Object.assign(stats, res.data || {})
  } catch { /* 统计失败不阻塞 */ }
}

const loadAll = async () => {
  query.pageNum = 1
  await Promise.all([loadFolders(), loadFiles(), loadStats()])
}

const onSearch = () => { query.pageNum = 1; loadFiles() }

const selectAll = () => { query.folderId = null; query.pageNum = 1; loadFiles() }

const onFolderClick = (data: any) => {
  query.folderId = data.id
  query.pageNum = 1
  loadFiles()
}

// ---------- 文件夹增删改 ----------
const folderDlg = reactive({ visible: false, isEdit: false, id: null as number | string | null, folderName: '', parentId: 0 as number | string })

const openCreateFolder = (parent: any) => {
  folderDlg.visible = true
  folderDlg.isEdit = false
  folderDlg.id = null
  folderDlg.folderName = ''
  folderDlg.parentId = parent ? String(parent.id) : (query.folderId ? String(query.folderId) : '0')
}

const openRenameFolder = (data: any) => {
  folderDlg.visible = true
  folderDlg.isEdit = true
  folderDlg.id = data.id
  folderDlg.folderName = data.folderName
  folderDlg.parentId = data.parentId ? String(data.parentId) : '0'
}

const saveFolder = async () => {
  if (!folderDlg.folderName.trim()) { ElMessage.warning('请输入文件夹名称'); return }
  if (folderDlg.isEdit) {
    await folderUpdateApi(folderDlg.id!, { folderName: folderDlg.folderName.trim(), parentId: folderDlg.parentId || 0 })
    ElMessage.success('文件夹已更新')
  } else {
    await folderCreateApi({ folderName: folderDlg.folderName.trim(), parentId: folderDlg.parentId || 0, nodeId: query.nodeId || null })
    ElMessage.success('文件夹已创建')
  }
  folderDlg.visible = false
  await Promise.all([loadFolders(), loadStats()])
}

const onDeleteFolder = async (data: any) => {
  await ElMessageBox.confirm(
    `确定删除文件夹「${data.folderName}」吗？将递归删除其全部子文件夹与文件（逻辑删除，可在数据库恢复）。`,
    '递归删除确认', { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  )
  await folderDeleteApi(data.id)
  ElMessage.success('文件夹已删除')
  if (query.folderId && String(query.folderId) === String(data.id)) query.folderId = null
  await Promise.all([loadFolders(), loadFiles(), loadStats()])
}

// ---------- 文件上传 ----------
const onUploadSuccess = (res: any) => {
  if (res && res.code === 0) {
    ElMessage.success('上传成功')
    loadFiles(); loadStats()
  } else {
    ElMessage.error(res?.message || '上传失败')
  }
}
const onUploadError = () => ElMessage.error('上传失败，请检查网络或重新登录')

// ---------- 文件操作 ----------
const onDownload = (row: any) => {
  const url = row.fileUrl || row.distributionAddress
  if (url) window.open(url, '_blank')
  else ElMessage.warning('暂无可访问的文件地址')
}

const metaDlg = reactive({ visible: false, id: null as number | string | null, originalName: '', fileDesc: '', folderId: 0 as number | string })
const openMeta = (row: any) => {
  metaDlg.visible = true
  metaDlg.id = row.id
  metaDlg.originalName = row.originalName || row.fileName || ''
  metaDlg.fileDesc = row.fileDesc || ''
  metaDlg.folderId = row.folderId ? String(row.folderId) : '0'
}
const saveMeta = async () => {
  await resourceUpdateApi({
    id: metaDlg.id,
    originalName: metaDlg.originalName,
    fileDesc: metaDlg.fileDesc,
    folderId: (metaDlg.folderId === '0' || metaDlg.folderId === 0 || metaDlg.folderId === '' || metaDlg.folderId == null) ? 0 : metaDlg.folderId
  })
  ElMessage.success('文件信息已保存')
  metaDlg.visible = false
  loadFiles()
}

const onDeleteFile = async (row: any) => {
  await ElMessageBox.confirm(`确定删除文件「${row.originalName || row.fileName}」吗？逻辑删除后可在数据库恢复。`, '删除确认', { type: 'warning' })
  await resourceDeleteApi(row.id)
  ElMessage.success('文件已删除')
  loadFiles(); loadStats()
}

const contentDlg = reactive({ visible: false, id: null as number | string | null, name: '', content: '', saving: false })
const openContent = async (row: any) => {
  if (!row.fileUrl || !String(row.fileUrl).startsWith('/upload/')) {
    if (row.distributionAddress) {
      ElMessage.info('旧远程分发资源本地无副本，已为你打开分发地址')
      window.open(row.distributionAddress, '_blank')
      return
    }
    ElMessage.warning('该资源不支持在线编辑')
    return
  }
  contentDlg.visible = true
  contentDlg.id = row.id
  contentDlg.name = row.originalName || row.fileName || ''
  contentDlg.content = ''
  try {
    const res: any = await resourceContentApi(row.id)
    contentDlg.content = res.data || ''
  } catch {
    contentDlg.visible = false
  }
}
const saveContent = async () => {
  contentDlg.saving = true
  try {
    await resourceSaveContentApi(contentDlg.id!, contentDlg.content)
    ElMessage.success('文件内容已保存')
    contentDlg.visible = false
    loadFiles()
  } finally {
    contentDlg.saving = false
  }
}

// ---------- 工具 ----------
const formatSize = (n: any) => {
  const v = Number(n || 0)
  if (v < 1024) return v + ' B'
  if (v < 1024 * 1024) return (v / 1024).toFixed(1) + ' KB'
  if (v < 1024 * 1024 * 1024) return (v / 1024 / 1024).toFixed(2) + ' MB'
  return (v / 1024 / 1024 / 1024).toFixed(2) + ' GB'
}
const extOf = (name?: string) => {
  if (!name) return ''
  const i = name.lastIndexOf('.')
  return i >= 0 ? name.slice(i).toLowerCase() : ''
}
const folderNameOf = (id: any) => (id ? (folderMap.value[String(id)]?.folderName || '未知文件夹') : '未分类')

onMounted(async () => {
  await Promise.all([loadNodes(), loadUsers()])
  await loadAll()
})
</script>

<style scoped>
.resource-page { padding: 4px; }
.stat-row { margin-bottom: 14px; }
.stat-card {
  display: flex; align-items: center; gap: 14px;
  padding: 18px 20px; border-radius: 14px; color: #fff;
  box-shadow: 0 8px 24px rgba(31, 78, 160, 0.12);
}
.stat-blue { background: linear-gradient(135deg, #2f7bff 0%, #5b9dff 100%); }
.stat-cyan { background: linear-gradient(135deg, #0ea5b7 0%, #38d0e0 100%); }
.stat-violet { background: linear-gradient(135deg, #7c5cff 0%, #a78bfa 100%); }
.stat-amber { background: linear-gradient(135deg, #f59e0b 0%, #fbbf24 100%); }
.stat-icon { font-size: 34px; opacity: 0.9; }
.stat-label { font-size: 13px; opacity: 0.92; }
.stat-value { font-size: 26px; font-weight: 700; line-height: 1.25; margin-top: 2px; }

.folder-card, .file-card { border-radius: 14px; border: 1px solid #e8eef7; }
.folder-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; gap: 4px; }
.folder-title { font-weight: 600; color: #1e293b; display: inline-flex; align-items: center; gap: 6px; white-space: nowrap; font-size: 13.5px; }
.folder-head .el-button { flex-shrink: 0; padding: 4px 6px; }
.all-files {
  display: flex; align-items: center; gap: 8px; padding: 8px 10px; border-radius: 8px;
  cursor: pointer; color: #475569; font-size: 14px; margin-bottom: 6px;
}
.all-files:hover { background: #f1f6ff; }
.all-files.active { background: #e8f1ff; color: #2f7bff; font-weight: 600; }
.tree-node { display: flex; align-items: center; gap: 6px; flex: 1; padding-right: 6px; }
.tree-folder-icon { color: #f5b544; }
.tree-label { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13.5px; }
.tree-ops { display: none; align-items: center; gap: 6px; }
.el-tree-node__content:hover .tree-ops { display: inline-flex; }
.op-icon { font-size: 14px; color: #94a3b8; cursor: pointer; }
.op-icon:hover { color: #2f7bff; }
.op-danger:hover { color: #ef4444; }

.toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; }
.toolbar-spacer { flex: 1; }
.crumb { font-size: 13px; color: #64748b; margin-bottom: 10px; display: flex; align-items: center; gap: 6px; }
.crumb b { color: #1e293b; }
.crumb-tip { color: #94a3b8; font-size: 12px; }
.file-table { border-radius: 10px; }
.file-icon { color: #2f7bff; margin-right: 6px; vertical-align: -2px; }
.file-name { color: #1e293b; font-size: 13.5px; text-decoration: none; }
a.file-name:hover { color: #2f7bff; text-decoration: underline; }
.legacy-tag { margin-left: 6px; }
.pager { display: flex; justify-content: flex-end; margin-top: 14px; }
</style>
