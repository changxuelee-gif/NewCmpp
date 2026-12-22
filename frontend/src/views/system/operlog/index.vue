<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.title" placeholder="操作模块, 如 用户管理" clearable style="width:220px" @keyup.enter="loadData" />
      <el-select v-model="query.status" placeholder="执行状态" clearable style="width:140px">
        <el-option label="成功" :value="0" />
        <el-option label="失败" :value="1" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="danger" :icon="Delete" :disabled="!selection.length" @click="onBatchDelete">批量删除</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe @selection-change="onSelectionChange">
      <el-table-column type="selection" width="46" />
      <el-table-column prop="title" label="操作模块" width="130" show-overflow-tooltip />
      <el-table-column label="类型" width="90" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="bizTag(row.businessType)">{{ bizText(row.businessType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="requestMethod" label="方法" width="80" align="center" />
      <el-table-column prop="requestUrl" label="请求地址" min-width="220" show-overflow-tooltip />
      <el-table-column prop="operName" label="操作人" width="110" show-overflow-tooltip>
        <template #default="{ row }">{{ row.operName || (row.operUserId ? `用户#${row.operUserId}` : '匿名') }}</template>
      </el-table-column>
      <el-table-column prop="operIp" label="IP" width="130" />
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 0 ? 'success' : 'danger'">
            {{ row.status === 0 ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="operTime" label="操作时间" width="175" />
      <el-table-column label="操作" width="90" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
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

    <el-dialog v-model="detail.visible" title="操作日志详情" width="680px">
      <el-descriptions :column="1" border v-if="detail.row">
        <el-descriptions-item label="操作模块">{{ detail.row.title }}</el-descriptions-item>
        <el-descriptions-item label="业务类型">{{ bizText(detail.row.businessType) }}</el-descriptions-item>
        <el-descriptions-item label="请求方法">{{ detail.row.requestMethod }} {{ detail.row.requestUrl }}</el-descriptions-item>
        <el-descriptions-item label="目标方法">{{ detail.row.method }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ detail.row.operName || detail.row.operUserId || '匿名' }}</el-descriptions-item>
        <el-descriptions-item label="IP / 地点">{{ detail.row.operIp }} {{ detail.row.operLocation || '' }}</el-descriptions-item>
        <el-descriptions-item label="操作时间">{{ detail.row.operTime }}</el-descriptions-item>
        <el-descriptions-item label="请求参数">
          <pre class="json-box">{{ pretty(detail.row.requestParam) }}</pre>
        </el-descriptions-item>
        <el-descriptions-item v-if="detail.row.errorMsg" label="异常信息">
          <pre class="json-box error">{{ detail.row.errorMsg }}</pre>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Delete } from '@element-plus/icons-vue'
import { operLogPage, operLogDelete } from '@/api/system'

// 操作日志 (licx 2026-12 阶段4)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const selection = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, title: '', status: undefined as number | undefined })

const BIZ: Record<string, string> = {
  INSERT: '新增', UPDATE: '修改', DELETE: '删除', GRANT: '授权',
  EXPORT: '导出', IMPORT: '导入', LOGIN: '登录', OTHER: '其他'
}
const bizText = (t: string) => BIZ[t] || t || '-'
const bizTag = (t: string) => ({ INSERT: 'success', UPDATE: 'primary', DELETE: 'danger', GRANT: 'warning', LOGIN: 'info' } as Record<string, string>)[t] || ''

const loadData = async () => {
  loading.value = true
  try {
    const res = await operLogPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      title: query.title || undefined, status: query.status
    })
    list.value = res.data.records
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}
const resetQuery = () => { query.title = ''; query.status = undefined; query.pageNum = 1; loadData() }
const onSelectionChange = (rows: any[]) => { selection.value = rows }

const onBatchDelete = async () => {
  const ids = selection.value.map((r) => r.id).join(',')
  await ElMessageBox.confirm(`确认删除选中的 ${selection.value.length} 条操作日志？`, '删除确认', { type: 'warning' })
  await operLogDelete(ids)
  ElMessage.success('已删除')
  loadData()
}

const detail = reactive({ visible: false, row: null as any })
const openDetail = (row: any) => { detail.row = row; detail.visible = true }
const pretty = (raw: string) => {
  if (!raw) return '-'
  try { return JSON.stringify(JSON.parse(raw), null, 2) } catch { return raw }
}

onMounted(loadData)
</script>

<style scoped>
.json-box {
  margin: 0;
  max-height: 220px;
  overflow: auto;
  background: #f8fafc;
  border-radius: 6px;
  padding: 8px 10px;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
.json-box.error { color: #dc2626; background: #fef2f2; }
</style>
