<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.username" placeholder="登录账号" clearable style="width:220px" @keyup.enter="loadData" />
      <el-select v-model="query.status" placeholder="登录状态" clearable style="width:140px">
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
      <el-table-column prop="username" label="登录账号" width="150" />
      <el-table-column prop="userId" label="用户ID" width="170" show-overflow-tooltip />
      <el-table-column prop="ip" label="登录IP" width="140" />
      <el-table-column prop="location" label="登录地点" width="140" show-overflow-tooltip>
        <template #default="{ row }">{{ row.location || '-' }}</template>
      </el-table-column>
      <el-table-column prop="browser" label="浏览器" width="130" show-overflow-tooltip>
        <template #default="{ row }">{{ row.browser || '-' }}</template>
      </el-table-column>
      <el-table-column prop="os" label="操作系统" width="130" show-overflow-tooltip>
        <template #default="{ row }">{{ row.os || '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 0 ? 'success' : 'danger'">
            {{ row.status === 0 ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="msg" label="提示信息" min-width="180" show-overflow-tooltip />
      <el-table-column prop="loginTime" label="登录时间" width="175" />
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
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Delete } from '@element-plus/icons-vue'
import { loginLogPage, loginLogDelete } from '@/api/system'

// 登录日志 (licx 2026-12 阶段4)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const selection = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, username: '', status: undefined as number | undefined })

const loadData = async () => {
  loading.value = true
  try {
    const res = await loginLogPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      username: query.username || undefined, status: query.status
    })
    list.value = res.data.records
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}
const resetQuery = () => { query.username = ''; query.status = undefined; query.pageNum = 1; loadData() }
const onSelectionChange = (rows: any[]) => { selection.value = rows }

const onBatchDelete = async () => {
  const ids = selection.value.map((r) => r.id).join(',')
  await ElMessageBox.confirm(`确认删除选中的 ${selection.value.length} 条登录日志？`, '删除确认', { type: 'warning' })
  await loginLogDelete(ids)
  ElMessage.success('已删除')
  loadData()
}

onMounted(loadData)
</script>
