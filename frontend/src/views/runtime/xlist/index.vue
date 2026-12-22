<template>
  <div class="xlist-runtime-page">
    <el-card shadow="never" class="head-card">
      <div class="head">
        <div class="head-left">
          <h2 class="title">{{ rt.listName || '列表视图' }}</h2>
          <el-tag size="small" :type="sourceTagType(rt.sourceType)">{{ sourceLabel(rt.sourceType) }}</el-tag>
          <el-tag v-if="isPublic" size="small" type="info">免业务权限入口(登录即可)</el-tag>
        </div>
        <div class="head-right">
          <el-button v-for="b in extButtons" :key="b.id" size="small" @click="onCustomButton(b)">
            {{ b.text || '自定义按钮' }}
          </el-button>
          <el-button size="small" @click="loadData">刷新</el-button>
        </div>
      </div>
    </el-card>

    <el-card v-if="searchItems.length" shadow="never" class="search-card">
      <el-form :inline="true" @submit.prevent>
        <el-form-item v-for="(s, i) in searchItems" :key="i" :label="s.title || s.field">
          <el-select v-if="s.ctrl === 'select' && Array.isArray(s.dataSource)" v-model="s.value" clearable
            :placeholder="'请选择' + (s.title || '')" style="width: 180px">
            <el-option v-for="(opt, oi) in s.dataSource" :key="oi" :label="Array.isArray(opt) ? opt[1] : opt"
              :value="Array.isArray(opt) ? opt[0] : opt" />
          </el-select>
          <el-date-picker v-else-if="s.ctrl === 'date'" v-model="s.value" type="date" value-format="YYYY-MM-DD"
            style="width: 180px" />
          <el-input v-else v-model="s.value" clearable :placeholder="'请输入' + (s.title || s.field)" style="width: 180px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="onSearch">查询</el-button>
          <el-button @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="table-card">
      <el-table :data="rows" v-loading="loading" border stripe size="default" style="width: 100%">
        <el-table-column v-if="showNumberer" type="index" label="#" width="56" align="center" />
        <el-table-column v-if="showCheckbox" type="selection" width="48" align="center" />
        <el-table-column v-for="col in visibleColumns" :key="col.field || col.title"
          :prop="col.field" :label="col.title || col.field" :width="col.width || undefined"
          :align="(col.align as any) || 'left'" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ formatCell(row, col) }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无数据" :image-size="80" />
        </template>
      </el-table>
      <div class="pager">
        <el-pagination background layout="total, sizes, prev, pager, next" :total="total"
          v-model:current-page="pageNum" v-model:page-size="pageSize" :page-sizes="[10, 20, 50, 100]"
          @current-change="loadData" @size-change="loadData" />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { xlistRuntimeConfig, xlistPublicRuntimeConfig, xlistData, xlistPublicData } from '@/api/formListConfig'

const route = useRoute()
const listId = String(route.query.listId || '')
const isPublic = route.query.public === '1'

const loading = ref(false)
const rt = ref<any>({ config: {} })
const rows = ref<any[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const searchItems = ref<any[]>([])
const extButtons = ref<any[]>([])

const visibleColumns = computed(() => (rt.value.config?.columns || []).filter((c: any) => c.isView !== false))
const showNumberer = computed(() => rt.value.config?.chkDisplayNumberer !== false)
const showCheckbox = computed(() => rt.value.config?.chkDisplayCheckbox !== false)

function sourceLabel(t?: string) {
  return t === 'sql' ? '自定义SQL' : t === 'url' ? '自定义URL' : '默认数据源'
}
function sourceTagType(t?: string) {
  return t === 'sql' ? 'warning' : t === 'url' ? 'success' : 'primary'
}

async function loadConfig() {
  const res: any = isPublic ? await xlistPublicRuntimeConfig(listId) : await xlistRuntimeConfig(listId)
  rt.value = res.data || { config: {} }
  const cfg = rt.value.config || {}
  const src = Array.isArray(cfg.search) ? cfg.search : []
  searchItems.value = src.filter((s: any) => s.enable !== false).map((s: any) => ({ ...s, value: '' }))
  extButtons.value = cfg.buttons?.ext || []
  if (cfg.pagesize) pageSize.value = Number(cfg.pagesize)
}

function buildWheres() {
  const wheres: any[] = []
  for (const s of searchItems.value) {
    if (s.value === '' || s.value === null || s.value === undefined) continue
    wheres.push({ field: s.field, op: s.op || '=', value: s.value, andor: 'and' })
  }
  return wheres
}

async function loadData() {
  if (!listId) { ElMessage.error('缺少 listId 参数'); return }
  loading.value = true
  try {
    const body = {
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      wheres: buildWheres(),
      sorts: rt.value.config?.defaultSort ? [rt.value.config.defaultSort] : []
    }
    const res: any = isPublic ? await xlistPublicData(listId, body) : await xlistData(listId, body)
    rows.value = res.data?.rows || []
    total.value = Number(res.data?.total || 0)
    if (res.data?.warnings?.length) {
      ElMessage.warning(res.data.warnings.join('; '))
    }
  } finally {
    loading.value = false
  }
}

function onSearch() { pageNum.value = 1; loadData() }
function onReset() {
  searchItems.value.forEach((s) => { s.value = '' })
  pageNum.value = 1
  loadData()
}

function formatCell(row: any, col: any) {
  const v = row[col.field]
  if (v === null || v === undefined) return ''
  if (typeof v === 'object') return JSON.stringify(v)
  return String(v)
}

function onCustomButton(b: any) {
  // 旧系统按钮客户端/服务端脚本由运行时模板执行; 新系统先以动作占位, 避免在前端 eval 任意脚本
  ElMessage.info('自定义按钮「' + (b.text || b.id) + '」已触发, 动作脚本由服务端脚本引擎承接')
}

onMounted(async () => {
  await loadConfig()
  await loadData()
})
</script>

<style scoped>
.xlist-runtime-page { padding: 16px; }
.head-card { margin-bottom: 12px; }
.head { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px; }
.head-left { display: flex; align-items: center; gap: 10px; }
.title { margin: 0; font-size: 18px; }
.head-right { display: flex; gap: 8px; flex-wrap: wrap; }
.search-card { margin-bottom: 12px; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
</style>
