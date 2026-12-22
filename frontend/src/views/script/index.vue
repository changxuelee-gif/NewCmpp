<template>
  <div class="script-page">
    <el-card shadow="never" class="glass-card">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-input v-model="query.keyword" placeholder="编码/名称/说明" clearable style="width: 240px" @keyup.enter="loadList" />
          <el-select v-model="query.scriptType" placeholder="脚本类型" clearable style="width: 170px">
            <el-option v-for="t in typeOptions" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
          <el-select v-model="query.status" placeholder="状态" clearable style="width: 120px">
            <el-option label="启用" :value="1" />
            <el-option label="停用" :value="0" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="loadList">查询</el-button>
          <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
        </div>
        <div class="toolbar-right">
          <el-button type="primary" :icon="Plus" @click="goEditor()">新建脚本</el-button>
          <el-button :icon="Upload" @click="importLegacy">导入旧脚本元数据</el-button>
        </div>
      </div>

      <el-table :data="list" v-loading="loading" stripe border style="margin-top: 14px">
        <el-table-column prop="scriptCode" label="脚本编码" min-width="180" show-overflow-tooltip />
        <el-table-column prop="scriptName" label="名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="类型" width="130">
          <template #default="{ row }">
            <el-tag size="small" type="info">{{ typeLabel(row.scriptType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="category" label="分类" width="100" show-overflow-tooltip />
        <el-table-column label="版本" width="80" align="center">
          <template #default="{ row }">v{{ row.currentVersion || 0 }}</template>
        </el-table-column>
        <el-table-column label="来源" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.source === 'legacy' ? 'warning' : 'success'">
              {{ row.source === 'legacy' ? '旧系统' : '新建' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="(v) => toggleStatus(row, v)" />
          </template>
        </el-table-column>
        <el-table-column prop="description" label="说明" min-width="200" show-overflow-tooltip />
        <el-table-column label="操作" width="260" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="goEditor(row.id)">编辑</el-button>
            <el-button link type="primary" size="small" @click="goDebug(row.id)">调试</el-button>
            <el-button link type="warning" size="small" @click="showVersions(row)">版本</el-button>
            <el-popconfirm title="确认删除该脚本? 版本历史将一并保留在库中。" @confirm="remove(row)">
              <template #reference>
                <el-button link type="danger" size="small">删除</el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pager"
        background
        layout="total, sizes, prev, pager, next, jumper"
        :total="total"
        :current-page="query.pageNum"
        :page-size="query.pageSize"
        :page-sizes="[10, 20, 50]"
        @current-change="onPage"
        @size-change="onSize"
      />
    </el-card>

    <!-- 版本历史抽屉 -->
    <el-drawer v-model="versionDrawer" :title="`版本历史 - ${current?.scriptCode || ''}`" size="520px">
      <el-timeline>
        <el-timeline-item v-for="v in versions" :key="v.id" :timestamp="fmtTime(v.createTime)" placement="top">
          <div class="ver-head">
            <el-tag size="small" type="success">v{{ v.versionNo }}</el-tag>
            <span class="ver-note">{{ v.changeNote || '保存' }}</span>
            <el-button link type="primary" size="small" @click="rollback(v)">回滚到此版本</el-button>
          </div>
          <pre class="ver-code">{{ v.content }}</pre>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-if="!versions.length" description="暂无版本快照" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Plus, Upload } from '@element-plus/icons-vue'
import {
  scriptDefPage, scriptDefRemove, scriptDefStatus,
  scriptDefVersions, scriptDefRollback, scriptDefImportLegacy
} from '@/api/script'

const router = useRouter()

const typeOptions = [
  { value: 'common', label: '公共脚本' },
  { value: 'form', label: '表单脚本' },
  { value: 'list', label: '列表脚本' },
  { value: 'interf', label: '接口脚本' },
  { value: 'interf_template', label: '接口模板' },
  { value: 'subscribe', label: '订阅脚本' },
  { value: 'task', label: '任务脚本' },
  { value: 'sysMenu', label: '系统菜单' },
  { value: 'runtimeConfig', label: '运行时配置' },
  { value: 'dynPage', label: '动态页面' },
  { value: 'dynPage_template', label: '动态页模板' },
  { value: 'dynPagePlus', label: '动态页面Plus' },
  { value: 'dynPagePlus_template', label: 'Plus模板' },
  { value: 'process', label: '流程脚本' },
  { value: 'process_exception', label: '流程异常' },
  { value: 'other', label: '其他' }
]
const typeLabel = (v: string) => typeOptions.find((t) => t.value === v)?.label || v || '其他'

const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', scriptType: '', status: undefined as number | undefined })

const versionDrawer = ref(false)
const current = ref<any>(null)
const versions = ref<any[]>([])

const loadList = async () => {
  loading.value = true
  try {
    const res = await scriptDefPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      scriptType: query.scriptType || undefined,
      status: query.status
    })
    list.value = res.data.records || []
    total.value = Number(res.data.total || 0)
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  query.keyword = ''; query.scriptType = ''; query.status = undefined; query.pageNum = 1
  loadList()
}
const onPage = (p: number) => { query.pageNum = p; loadList() }
const onSize = (s: number) => { query.pageSize = s; query.pageNum = 1; loadList() }

const goEditor = (id?: string | number) => router.push(id ? `/script/editor/${id}` : '/script/editor')
const goDebug = (id: string | number) => router.push({ path: '/script/debug', query: { scriptId: String(id) } })

const toggleStatus = async (row: any, v: boolean) => {
  await scriptDefStatus(row.id, v ? 1 : 0)
  ElMessage.success(v ? '已启用' : '已停用')
  loadList()
}
const remove = async (row: any) => {
  await scriptDefRemove(row.id)
  ElMessage.success('已删除')
  loadList()
}

const showVersions = async (row: any) => {
  current.value = row
  versionDrawer.value = true
  const res = await scriptDefVersions(row.id)
  versions.value = res.data || []
}
const rollback = async (v: any) => {
  await ElMessageBox.confirm(`确认回滚到 v${v.versionNo}? 系统会把该版本内容复制为最新版本(历史不丢失)。`, '版本回滚', { type: 'warning' })
  await scriptDefRollback(current.value.id, v.versionNo, `回滚到 v${v.versionNo}`)
  ElMessage.success('回滚成功, 已生成新版本')
  versionDrawer.value = false
  loadList()
}

// 旧 cmpp_script 元数据导入: 迁移器导出 JSON 后, 可在此选择文件; 这里直接提示用迁移脚本
const importLegacy = () => {
  ElMessageBox.alert(
    '旧 cmpp_script 共 44 条元数据(id/name/nodeid/creator/intro)。请在工程目录执行:\n' +
    'python3 migration/script/export_legacy_scripts.py\n' +
    'python3 migration/script/import_legacy_scripts.py\n' +
    '导入后可在本列表按"旧系统"来源查看。脚本源码旧库未以独立表存储, 需在编辑器中补录。',
    '旧脚本元数据迁移', { confirmButtonText: '知道了' })
}

const fmtTime = (t: string) => (t ? t.replace('T', ' ').slice(0, 19) : '')

onMounted(loadList)
</script>

<style scoped>
.script-page { padding: 16px; }
.glass-card { border-radius: 14px; border: 1px solid rgba(64, 158, 255, 0.12); }
.toolbar { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 10px; }
.toolbar-left { display: flex; gap: 10px; flex-wrap: wrap; }
.pager { margin-top: 14px; justify-content: flex-end; }
.ver-head { display: flex; align-items: center; gap: 10px; margin-bottom: 6px; }
.ver-note { color: #606266; font-size: 13px; flex: 1; }
.ver-code {
  background: #0f172a; color: #d7e3f4; padding: 10px; border-radius: 8px;
  font-size: 12px; max-height: 220px; overflow: auto; white-space: pre-wrap; word-break: break-all;
}
</style>
