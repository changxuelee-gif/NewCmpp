<template>
  <!-- 运行时门户-表单填报列表(业务操作人员): 对齐旧 runtime/tplform/list + xform 填报入口 (licx 2026-12 阶段9b-6b-2b) -->
  <div class="rt-page">
    <el-card shadow="never" class="rt-card">
      <div class="rt-toolbar">
        <div class="rt-title">
          <el-icon><EditPen /></el-icon>
          <span>表单填报</span>
          <el-tag size="small" type="info" effect="plain" class="rt-sub">当前节点可填报的已发布表单</el-tag>
        </div>
        <div class="rt-search">
          <el-input v-model="keyword" placeholder="表单名称 / 编码" clearable style="width: 240px"
            @keyup.enter="onSearch" @clear="onSearch">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </div>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe class="rt-table">
        <el-table-column prop="formName" label="表单名称" min-width="220" show-overflow-tooltip />
        <el-table-column prop="formCode" label="表单编码" width="180" show-overflow-tooltip />
        <el-table-column label="版本" width="90" align="center">
          <template #default="{ row }">v{{ row.version || 1 }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '已发布' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="说明" min-width="180" show-overflow-tooltip />
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 1" type="primary" link :icon="Edit" @click="onFill(row)">立即填报</el-button>
            <el-tooltip v-else content="草稿表单尚未发布, 暂不可填报" placement="top">
              <el-button type="info" link disabled>未发布</el-button>
            </el-tooltip>
          </template>
        </el-table-column>
        <template #empty><el-empty description="当前节点暂无可填报表单" /></template>
      </el-table>

      <div class="rt-pager">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="load"
          @current-change="load"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search, Refresh, Edit, EditPen } from '@element-plus/icons-vue'
import { rtFormsPage } from '@/api/portalRuntime'

// 运行时表单列表: 登录即可, 后端按节点授权 + data_scope 灰度过滤
const router = useRouter()
const loading = ref(false)
const rows = ref<any[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const keyword = ref('')

async function load() {
  loading.value = true
  try {
    const res = await rtFormsPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined
    })
    rows.value = res.data?.records || []
    total.value = Number(res.data?.total || 0)
  } finally {
    loading.value = false
  }
}

function onSearch() {
  pageNum.value = 1
  load()
}
function onReset() {
  keyword.value = ''
  pageNum.value = 1
  load()
}
function onFill(row: any) {
  router.push(`/runtime/form/fill/${row.id}`)
}

onMounted(load)
</script>

<style scoped>
.rt-page { padding: 4px; }
.rt-card { border-radius: 14px; }
.rt-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 14px; }
.rt-title { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; color: #0f2748; }
.rt-sub { font-weight: 400; }
.rt-search { display: flex; align-items: center; gap: 8px; }
.rt-table { width: 100%; }
.rt-pager { display: flex; justify-content: flex-end; margin-top: 14px; }
</style>
