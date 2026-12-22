<template>
  <!-- 运行时门户-资源中心(阶段18a): 对齐旧 runtime/resource + ResourceMgrAction 操作链 (licx 2026-12) -->
  <div class="rt-page res-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><FolderOpened /></el-icon>
          <span>资源中心</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">当前节点资源 · 登录即可使用</el-tag>
        </div>
        <div class="rt-actions">
          <el-input
            v-model="keyword"
            placeholder="搜索文件名 / 描述"
            clearable
            style="width: 210px"
            @keyup.enter="onSearch"
            @clear="onSearch"
          >
            <template #append>
              <el-button :icon="Search" @click="onSearch" />
            </template>
          </el-input>
          <el-button :icon="Refresh" @click="loadAll">刷新</el-button>
          <el-button type="primary" :icon="Upload" @click="triggerUpload">上传文件</el-button>
          <el-button :icon="FolderAdd" @click="openFolderDialog(0)">新建文件夹</el-button>
          <input ref="fileInputRef" type="file" style="display: none" @change="onFilePicked" />
        </div>
      </div>

      <div class="res-body">
        <!-- 左: 文件夹树(平铺接口前端组树) -->
        <div class="res-tree">
          <div class="tree-head">
            <span>文件夹</span>
            <el-button text size="small" :icon="Plus" @click="openFolderDialog(0)">根目录新建</el-button>
          </div>
          <el-tree
            ref="treeRef"
            :data="treeData"
            :props="{ label: 'folderName', children: 'children' }"
            node-key="id"
            highlight-current
            default-current-node-key="0"
            :expand-on-click-node="false"
            @node-click="onFolderClick"
          >
            <template #default="{ data }">
              <span class="tree-node">
                <el-icon class="tree-ico"><Folder /></el-icon>
                <span class="tree-label" :title="data.folderName">{{ data.folderName }}</span>
                <span v-if="data.id !== 0" class="tree-ops" @click.stop>
                  <el-icon title="重命名" @click="openRename(data)"><EditPen /></el-icon>
                  <el-icon title="删除(含子文件夹与文件)" @click="onDeleteFolder(data)"><Delete /></el-icon>
                </span>
              </span>
            </template>
          </el-tree>
        </div>

        <!-- 右: 面包屑 + 文件表 -->
        <div class="res-table">
          <div class="crumb">
            <el-breadcrumb separator="/">
              <el-breadcrumb-item @click="selectFolder(0)">根目录</el-breadcrumb-item>
              <el-breadcrumb-item v-for="c in crumbPath" :key="c.id" @click="selectFolder(c.id)">
                {{ c.folderName }}
              </el-breadcrumb-item>
            </el-breadcrumb>
            <span v-if="currentFolderId !== 0" class="cur-folder-ops">
              <el-button size="small" text :icon="EditPen" @click="openRename(currentFolder)">重命名</el-button>
              <el-button size="small" text type="danger" :icon="Delete" @click="onDeleteFolder(currentFolder)">
                删除文件夹
              </el-button>
            </span>
          </div>

          <el-table :data="records" v-loading="loading" size="default" stripe>
            <el-table-column label="文件名" min-width="240">
              <template #default="{ row }">
                <el-icon class="file-ico"><Document /></el-icon>
                <span class="file-name" :title="row.originalName || row.fileName">
                  {{ row.originalName || row.fileName }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="大小" width="104">
              <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
            </el-table-column>
            <el-table-column label="类型" width="100" prop="fileType" />
            <el-table-column label="上传人" width="110" prop="author" />
            <el-table-column label="上传时间" width="168">
              <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="210" fixed="right">
              <template #default="{ row }">
                <el-button size="small" text type="primary" @click="onDownload(row)">下载</el-button>
                <el-button size="small" text type="primary" @click="onEditContent(row)">编辑</el-button>
                <el-button size="small" text type="danger" @click="onDeleteFile(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="该文件夹暂无文件" :image-size="80" />
            </template>
          </el-table>

          <div class="pager">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="total"
              v-model:current-page="pageNum"
              v-model:page-size="pageSize"
              :page-sizes="[12, 24, 48]"
              @current-change="loadFiles"
              @size-change="loadFiles"
            />
          </div>
        </div>
      </div>
    </el-card>

    <!-- 新建 / 重命名文件夹 -->
    <el-dialog
      v-model="folderDialog.visible"
      :title="folderDialog.mode === 'create' ? '新建文件夹' : '重命名文件夹'"
      width="420px"
    >
      <el-form @submit.prevent>
        <el-form-item label="文件夹名称">
          <el-input
            v-model="folderDialog.name"
            placeholder="请输入文件夹名称"
            maxlength="64"
            show-word-limit
            @keyup.enter="submitFolder"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="folderDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="folderDialog.saving" @click="submitFolder">确定</el-button>
      </template>
    </el-dialog>

    <!-- 文本资源在线编辑 -->
    <el-dialog v-model="contentDialog.visible" :title="'编辑文本资源 - ' + (contentDialog.name || '')" width="720px" top="6vh">
      <el-input v-model="contentDialog.content" type="textarea" :rows="18" placeholder="仅支持本地存储的文本资源在线编辑" />
      <template #footer>
        <el-button @click="contentDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="contentDialog.saving" @click="submitContent">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  FolderOpened, Refresh, Search, Upload, FolderAdd, Folder, Plus,
  EditPen, Delete, Document
} from '@element-plus/icons-vue'
import { useNodeStore } from '@/stores/node'
import { useRoute } from 'vue-router'
import {
  rtResourcePage, rtFolderList, rtResourceUpload, rtFolderCreate,
  rtFolderRename, rtFolderDelete, rtResourceDelete, rtResourceContent, rtResourceSaveContent,
  type RtResourceFile, type RtResourceFolder
} from '@/api/portalRuntime'

// 运行时资源中心(阶段18a): 登录即可, 后端 /portal/resources 按 nodeId 节点授权兜底
const nodeStore = useNodeStore()
const route = useRoute()
// '0'=全部视角时不传 nodeId, 由后端回退会话当前节点; 具体节点显式传递
const nodeIdParam = computed(() => {
  const n = nodeStore.currentNodeId
  return n && n !== '0' ? n : undefined
})

const loading = ref(false)
const records = ref<RtResourceFile[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(12)
const keyword = ref('')

const folders = ref<RtResourceFolder[]>([])
const treeData = ref<any[]>([])
const currentFolderId = ref<number | string>(0)
const treeRef = ref<any>()
const fileInputRef = ref<HTMLInputElement>()

const folderMap = computed(() => {
  const m = new Map<string, RtResourceFolder>()
  folders.value.forEach((f) => f.id != null && m.set(String(f.id), f))
  return m
})
const currentFolder = computed<RtResourceFolder | undefined>(() =>
  currentFolderId.value === 0 ? undefined : folderMap.value.get(String(currentFolderId.value))
)
// 面包屑: 从当前文件夹沿 parentId 向上
const crumbPath = computed(() => {
  const path: RtResourceFolder[] = []
  let cur = currentFolder.value
  let guard = 0
  while (cur && guard < 32) {
    path.unshift(cur)
    const pid = cur.parentId
    if (pid == null || Number(pid) === 0) break
    cur = folderMap.value.get(String(pid))
    guard++
  }
  return path
})

function buildTree(list: RtResourceFolder[]) {
  const byId = new Map<string, any>()
  list.forEach((f) => byId.set(String(f.id), { ...f, children: [] }))
  const roots: any[] = []
  byId.forEach((node) => {
    const pid = node.parentId == null ? '0' : String(node.parentId)
    if (pid === '0' || !byId.has(pid)) {
      roots.push(node)
    } else {
      byId.get(pid).children.push(node)
    }
  })
  treeData.value = [{ id: 0, folderName: '根目录', children: roots }]
}

async function loadFolders() {
  try {
    const res = await rtFolderList(nodeIdParam.value)
    folders.value = res.data || []
    buildTree(folders.value)
  } catch {
    // 节点未授权/无配置时由拦截器提示, 树置空
    folders.value = []
    treeData.value = [{ id: 0, folderName: '根目录', children: [] }]
  }
}

async function loadFiles() {
  loading.value = true
  try {
    const res = await rtResourcePage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      folderId: currentFolderId.value,
      nodeId: nodeIdParam.value
    })
    records.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}

async function loadAll() {
  await Promise.all([loadFolders(), loadFiles()])
}

function onSearch() {
  pageNum.value = 1
  loadFiles()
}

function selectFolder(id: number | string) {
  currentFolderId.value = id
  pageNum.value = 1
  treeRef.value?.setCurrentKey?.(id)
  loadFiles()
}

function onFolderClick(data: any) {
  selectFolder(data.id)
}

// ---------- 上传 ----------
function triggerUpload() {
  fileInputRef.value?.click()
}
async function onFilePicked(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const fd = new FormData()
  fd.append('file', file)
  if (nodeIdParam.value != null) fd.append('nodeId', String(nodeIdParam.value))
  if (currentFolderId.value !== 0) fd.append('folderId', String(currentFolderId.value))
  try {
    await rtResourceUpload(fd)
    ElMessage.success(`文件「${file.name}」上传成功`)
    await loadFiles()
    await loadFolders()
  } catch {
    // 错误提示由请求拦截器统一弹出
  }
}

// ---------- 文件夹新建/重命名 ----------
const folderDialog = ref({ visible: false, mode: 'create' as 'create' | 'rename', id: '' as number | string, parentId: 0 as number | string, name: '', saving: false })
function openFolderDialog(parentId: number | string) {
  folderDialog.value = { visible: true, mode: 'create', id: '', parentId, name: '', saving: false }
}
function openRename(data: RtResourceFolder) {
  folderDialog.value = { visible: true, mode: 'rename', id: data.id!, parentId: data.parentId ?? 0, name: data.folderName || '', saving: false }
}
async function submitFolder() {
  const name = folderDialog.value.name.trim()
  if (!name) {
    ElMessage.warning('请输入文件夹名称')
    return
  }
  folderDialog.value.saving = true
  try {
    if (folderDialog.value.mode === 'create') {
      await rtFolderCreate({ folderName: name, parentId: folderDialog.value.parentId, nodeId: nodeIdParam.value })
      ElMessage.success('文件夹已创建')
    } else {
      await rtFolderRename(folderDialog.value.id, name)
      ElMessage.success('已重命名')
    }
    folderDialog.value.visible = false
    await loadFolders()
  } finally {
    folderDialog.value.saving = false
  }
}

async function onDeleteFolder(data: RtResourceFolder) {
  try {
    await ElMessageBox.confirm(
      `确定删除文件夹「${data.folderName}」吗？其下子文件夹与文件将一并逻辑删除。`,
      '删除确认', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  await rtFolderDelete(data.id!)
  ElMessage.success('文件夹已删除')
  if (String(currentFolderId.value) === String(data.id)) selectFolder(0)
  else await loadFolders()
  await loadFiles()
}

// ---------- 文件删除/下载/编辑 ----------
async function onDeleteFile(row: RtResourceFile) {
  try {
    await ElMessageBox.confirm(`确定删除文件「${row.originalName || row.fileName}」吗？`, '删除确认', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  await rtResourceDelete(row.id!)
  ElMessage.success('文件已删除')
  loadFiles()
}

function onDownload(row: RtResourceFile) {
  if (!row.fileUrl) {
    ElMessage.warning('该资源无可用下载地址')
    return
  }
  window.open(row.fileUrl, '_blank')
}

const contentDialog = ref({ visible: false, id: '' as number | string, name: '', content: '', saving: false })
async function onEditContent(row: RtResourceFile) {
  try {
    const res = await rtResourceContent(row.id!)
    contentDialog.value = {
      visible: true, id: row.id!, name: row.originalName || row.fileName || '',
      content: res.data || '', saving: false
    }
  } catch {
    // 旧远程分发文件/非文本资源会由后端返回明确错误, 拦截器提示
  }
}
async function submitContent() {
  contentDialog.value.saving = true
  try {
    await rtResourceSaveContent(contentDialog.value.id, contentDialog.value.content)
    ElMessage.success('内容已保存')
    contentDialog.value.visible = false
    loadFiles()
  } finally {
    contentDialog.value.saving = false
  }
}

// ---------- 格式化 ----------
function formatSize(bytes?: number) {
  if (bytes == null || isNaN(Number(bytes))) return '—'
  const n = Number(bytes)
  if (n < 1024) return n + ' B'
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB'
  if (n < 1024 * 1024 * 1024) return (n / 1024 / 1024).toFixed(1) + ' MB'
  return (n / 1024 / 1024 / 1024).toFixed(2) + ' GB'
}
function formatTime(v: any) {
  if (!v) return ''
  const n = Number(v)
  const d = isNaN(n) ? new Date(v) : new Date(n)
  if (isNaN(d.getTime())) return String(v)
  const p = (x: number) => String(x).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

// 顶部切换节点后重新加载(PortalLayout 切换节点不整页刷新)
watch(() => nodeStore.currentNodeId, () => {
  currentFolderId.value = 0
  keyword.value = ''
  pageNum.value = 1
  loadAll()
})

onMounted(async () => {
  await nodeStore.init()
  // 支持 ?folderId= 深链到指定文件夹(便于分享/书签与验收); 缺省进入根目录
  const qf = route.query.folderId ? String(route.query.folderId) : '0'
  currentFolderId.value = qf
  await loadAll()
  await nextTick()
  treeRef.value?.setCurrentKey?.(qf === '0' ? 0 : qf)
})
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 14px; flex-wrap: wrap; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.rt-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.res-body { display: flex; gap: 14px; align-items: stretch; }
.res-tree { width: 248px; flex-shrink: 0; border: 1px solid #e6edf7; border-radius: 12px; padding: 10px; background: #f8fbff; max-height: 62vh; overflow-y: auto; }
.tree-head { display: flex; align-items: center; justify-content: space-between; font-size: 13px; font-weight: 700; color: #334155; padding: 2px 4px 8px; }
.tree-node { display: flex; align-items: center; gap: 6px; flex: 1; min-width: 0; }
.tree-ico { color: #f0b429; flex-shrink: 0; }
.tree-label { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }
.tree-ops { display: none; align-items: center; gap: 6px; color: #94a3b8; }
.tree-ops .el-icon { cursor: pointer; }
.tree-ops .el-icon:hover { color: #2f7bff; }
.el-tree-node__content:hover .tree-ops { display: inline-flex; }
.res-table { flex: 1; min-width: 0; }
.crumb { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 10px; flex-wrap: wrap; }
.cur-folder-ops { display: inline-flex; gap: 4px; }
.file-ico { color: #2f7bff; margin-right: 6px; vertical-align: -2px; }
.file-name { font-size: 13.5px; color: #1e293b; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
@media (max-width: 900px) {
  .res-body { flex-direction: column; }
  .res-tree { width: 100%; max-height: 240px; }
}
</style>
