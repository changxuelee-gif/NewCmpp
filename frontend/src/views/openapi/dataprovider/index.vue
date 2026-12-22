<template>
  <div class="dp-page">
    <el-alert type="info" :closable="false" show-icon class="dp-tip">
      <template #title>
        旧 DataProvider 通用数据查询兼容（保真 <b>/runtime/dataProvider.jhtml</b> 与 <b>!getDataById.jhtml</b>）。
        新系统统一映射 form_data 白名单参数化查询，保留 nodeId/formId/from/fields/where/q/sorts/start/limit/callback/ext 调用形态；
        旧裸 where/sorts 已做字段白名单与参数化加固，JSONP 回调名需合法。
      </template>
    </el-alert>

    <el-card shadow="never" class="dp-card">
      <template #header><span class="card-title">查询参数（对齐旧 DataProviderAction）</span></template>
      <el-form :model="form" label-width="92px" label-position="right">
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="节点">
              <el-select v-model="form.nodeId" placeholder="选择节点" clearable filterable style="width:100%">
                <el-option v-for="n in nodes" :key="n.id" :label="nodeLabel(n)" :value="n.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="表单">
              <el-select v-model="form.formId" placeholder="选择或输入旧 formId/formCode" filterable allow-create default-first-option style="width:100%">
                <el-option v-for="f in forms" :key="f.id" :label="`${f.formName}（${f.formCode || f.id}）`" :value="f.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="来源 from">
              <el-radio-group v-model="form.from">
                <el-radio-button value="db">db 直查</el-radio-button>
                <el-radio-button value="service">service 搜索</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="返回字段">
              <el-input v-model="form.fields" placeholder="* 或 title,id,amount" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="where">
              <el-input v-model="form.where" placeholder="id>5 and status=1（安全解析）" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="关键字 q">
              <el-input v-model="form.q" placeholder="搜索关键字" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="排序 sorts">
              <el-input v-model="form.sorts" placeholder="id desc,title asc 或 JSON" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="start">
              <el-input-number v-model="form.start" :min="0" :controls="false" style="width:100%" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="limit">
              <el-input-number v-model="form.limit" :min="0" :max="1000" :controls="false" style="width:100%" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="callback">
              <el-input v-model="form.callback" placeholder="JSONP 回调(可选)" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="ext">
              <el-input v-model="form.ext" placeholder="JSONP 第二参数原文(可选)" />
            </el-form-item>
          </el-col>
        </el-row>
        <div class="dp-actions">
          <el-button type="primary" :loading="loading" @click="runQuery">执行查询</el-button>
          <el-button @click="resetForm">重置</el-button>
          <el-button @click="copyLegacyUrl">复制旧 jhtml URL</el-button>
        </div>
      </el-form>
    </el-card>

    <el-card shadow="never" class="dp-card">
      <template #header>
        <div class="result-head">
          <span class="card-title">查询结果</span>
          <span v-if="result" class="result-meta">
            totalCount=<b>{{ result.totalCount }}</b> · 返回 {{ rows.length }} 行 · 耗时 {{ costMs }}ms
          </span>
        </div>
      </template>
      <el-empty v-if="!result" description="填写参数后点击「执行查询」" />
      <el-tabs v-else v-model="activeTab">
        <el-tab-pane label="表格视图" name="table">
          <el-table :data="rows" border stripe size="small" max-height="460" style="width:100%">
            <el-table-column v-for="col in columns" :key="col" :prop="col" :label="col" min-width="140" show-overflow-tooltip />
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="原始 JSON" name="json">
          <pre class="json-pre">{{ jsonText }}</pre>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { nodeList } from '@/api/system'
import { dataProviderQueryApi } from '@/api/runtimeCompat'

const nodes = ref<any[]>([])
const forms = ref<any[]>([])
const loading = ref(false)
const result = ref<any>(null)
const costMs = ref(0)
const activeTab = ref('table')

const form = reactive({
  nodeId: null as any, formId: null as any, from: 'db', fields: '*',
  where: '', q: '', sorts: '', start: 0, limit: 20, callback: '', ext: ''
})

const rows = computed(() => result.value?.data || [])
const columns = computed(() => {
  const set = new Set<string>()
  rows.value.forEach((r: any) => Object.keys(r || {}).forEach((k) => set.add(k)))
  return Array.from(set)
})
const jsonText = computed(() => JSON.stringify(result.value, null, 2))

const nodeLabel = (n: any) => `${n.nodeCode || ''} ${n.nodeName || ''}`.trim()

async function loadNodes() {
  try { const res: any = await nodeList(); nodes.value = res.data || [] } catch { /* ignore */ }
}
async function loadForms() {
  try {
    const res: any = await request.get('/forms/page', { params: { pageNum: 1, pageSize: 500 } })
    forms.value = res.data?.records || []
  } catch { /* ignore */ }
}

async function runQuery() {
  if (!form.nodeId) { ElMessage.warning('请选择节点'); return }
  if (!form.formId) { ElMessage.warning('请选择或输入表单'); return }
  loading.value = true
  const t0 = performance.now()
  try {
    const payload: any = { ...form }
    Object.keys(payload).forEach((k) => { if (payload[k] === '' || payload[k] === null) delete payload[k] })
    const res: any = await dataProviderQueryApi(payload)
    result.value = res.data
    costMs.value = Math.round(performance.now() - t0)
    activeTab.value = 'table'
  } catch (e: any) {
    ElMessage.error(e?.message || '查询失败')
  } finally {
    loading.value = false
  }
}

function resetForm() {
  Object.assign(form, { nodeId: null, formId: null, from: 'db', fields: '*', where: '', q: '', sorts: '', start: 0, limit: 20, callback: '', ext: '' })
  result.value = null
}

function copyLegacyUrl() {
  const params = new URLSearchParams()
  Object.entries(form).forEach(([k, v]) => { if (v !== '' && v !== null && v !== undefined) params.set(k, String(v)) })
  const url = `/runtime/dataProvider.jhtml?${params.toString()}`
  navigator.clipboard.writeText(url).then(() => ElMessage.success('已复制旧 jhtml URL（同源相对路径）'))
}

onMounted(() => { loadNodes(); loadForms() })
</script>

<style scoped>
.dp-page { padding: 16px; }
.dp-tip { margin-bottom: 14px; }
.dp-card { margin-bottom: 16px; border-radius: 14px; }
.card-title { font-weight: 600; font-size: 15px; }
.dp-actions { display: flex; gap: 10px; justify-content: flex-end; margin-top: 4px; }
.result-head { display: flex; align-items: center; justify-content: space-between; }
.result-meta { font-size: 13px; color: #909399; }
.json-pre { background: #0f172a; color: #e2e8f0; padding: 14px; border-radius: 10px; max-height: 460px; overflow: auto; font-size: 12.5px; line-height: 1.6; }
</style>
