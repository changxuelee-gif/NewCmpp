<template>
  <div class="plugin-page">
    <el-card shadow="never" class="glass-card">
      <el-tabs v-model="activeTab">
        <!-- 内置插件 -->
        <el-tab-pane label="内置插件(沙箱可用)" name="builtin">
          <div class="builtin-grid">
            <el-card v-for="p in builtin" :key="p.code" shadow="hover" class="plugin-card">
              <div class="plugin-head">
                <span class="plugin-code">{{ p.code }}</span>
                <el-tag size="small" type="success">{{ p.category }}</el-tag>
              </div>
              <div class="plugin-name">{{ p.name }}</div>
              <div class="plugin-desc">{{ p.description }}</div>
              <div class="plugin-scope">适用: {{ p.scope }}</div>
              <el-divider style="margin: 10px 0" />
              <div class="method-list">
                <div v-for="m in parseMethods(p.methods)" :key="m.name" class="method-item">
                  <span class="method-sig">{{ m.name }}({{ m.params }})</span>
                  <span class="method-ret">→ {{ m.returnType }}</span>
                </div>
              </div>
            </el-card>
          </div>
        </el-tab-pane>

        <!-- 旧工作流插件归档 -->
        <el-tab-pane label="旧工作流插件归档(cmpp_wf_plugin_def)" name="legacy">
          <div class="toolbar">
            <el-input v-model="query.keyword" placeholder="插件名/收件人/配置编码" clearable style="width: 240px" @keyup.enter="loadLegacy" />
            <el-select v-model="query.pluginType" placeholder="类型" clearable style="width: 140px">
              <el-option label="动作(pluginType=0)" :value="0" />
              <el-option label="条件(pluginType=2)" :value="2" />
            </el-select>
            <el-input-number v-model="query.nodeId" placeholder="节点ID" :min="1" controls-position="right" style="width: 140px" />
            <el-button type="primary" :icon="Search" @click="loadLegacy">查询</el-button>
            <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
            <div class="toolbar-right">
              <el-button type="primary" :icon="Upload" @click="importLegacy">导入旧插件(155条)</el-button>
            </div>
          </div>

          <el-table :data="legacyList" v-loading="loading" stripe border style="margin-top: 14px">
            <el-table-column prop="legacyId" label="旧ID" width="80" align="center" />
            <el-table-column prop="pluginName" label="插件名称" min-width="150" show-overflow-tooltip />
            <el-table-column label="类型" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.pluginType === 2 ? 'warning' : 'primary'">
                  {{ row.pluginType === 2 ? '条件' : '动作' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="nodeId" label="节点" width="80" align="center" />
            <el-table-column prop="activityId" label="活动ID" width="90" align="center" />
            <el-table-column prop="cfgCode" label="画布配置" width="120" show-overflow-tooltip />
            <el-table-column prop="mailTo" label="邮件收件人" min-width="180" show-overflow-tooltip />
            <el-table-column prop="smsTo" label="短信" width="100" show-overflow-tooltip />
            <el-table-column prop="scriptType" label="脚本类型" width="110" />
            <el-table-column label="异常中断" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.stopOnException === 'Y' ? 'danger' : 'info'">
                  {{ row.stopOnException === 'Y' ? '中断' : '继续' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right" align="center">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="showRaw(row)">原始JSON</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            class="pager" background layout="total, sizes, prev, pager, next"
            :total="legacyTotal" :current-page="query.pageNum" :page-size="query.pageSize"
            :page-sizes="[10, 20, 50]" @current-change="onPage" @size-change="onSize"
          />
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="rawDrawer" title="旧插件原始 JSON" width="640px">
      <pre class="raw-json">{{ rawText }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Upload } from '@element-plus/icons-vue'
import { scriptPluginBuiltin, scriptPluginLegacyPage, scriptPluginLegacyImport } from '@/api/script'

const activeTab = ref('builtin')
const builtin = ref<any[]>([])

const loading = ref(false)
const legacyList = ref<any[]>([])
const legacyTotal = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', pluginType: undefined as number | undefined, nodeId: undefined as number | undefined })

const rawDrawer = ref(false)
const rawText = ref('')

const loadBuiltin = async () => {
  const res = await scriptPluginBuiltin()
  builtin.value = res.data || []
}
const parseMethods = (json: string) => {
  try { return JSON.parse(json || '[]') } catch { return [] }
}

const loadLegacy = async () => {
  loading.value = true
  try {
    const res = await scriptPluginLegacyPage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      pluginType: query.pluginType,
      nodeId: query.nodeId
    })
    legacyList.value = res.data.records || []
    legacyTotal.value = Number(res.data.total || 0)
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  query.keyword = ''; query.pluginType = undefined; query.nodeId = undefined; query.pageNum = 1
  loadLegacy()
}
const onPage = (p: number) => { query.pageNum = p; loadLegacy() }
const onSize = (s: number) => { query.pageSize = s; query.pageNum = 1; loadLegacy() }

const showRaw = (row: any) => {
  rawText.value = row.rawJson ? JSON.stringify(JSON.parse(row.rawJson), null, 2) : '(无)'
  rawDrawer.value = true
}

const importLegacy = () => {
  ElMessageBox.alert(
    '旧 cmpp_wf_plugin_def 共 155 条(动作110/条件45)。请在工程目录执行:\n' +
    'python3 migration/script/export_legacy_scripts.py\n' +
    'python3 migration/script/import_legacy_scripts.py\n' +
    '导入后在本 Tab 分页查看, 原始行 JSON 完整保留。',
    '旧工作流插件迁移', { confirmButtonText: '知道了' })
}

onMounted(() => {
  loadBuiltin()
  loadLegacy()
})
</script>

<style scoped>
.plugin-page { padding: 16px; }
.glass-card { border-radius: 14px; border: 1px solid rgba(64, 158, 255, 0.12); }
.builtin-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 14px; }
.plugin-card { border-radius: 12px; }
.plugin-head { display: flex; justify-content: space-between; align-items: center; }
.plugin-code { font-family: Menlo, Consolas, monospace; font-weight: 700; color: #2563eb; font-size: 15px; }
.plugin-name { font-weight: 600; margin: 6px 0 4px; color: #1f2d3d; }
.plugin-desc { color: #606266; font-size: 13px; line-height: 1.6; min-height: 40px; }
.plugin-scope { color: #909399; font-size: 12px; margin-top: 6px; }
.method-list { display: flex; flex-direction: column; gap: 6px; }
.method-item { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; }
.method-sig { font-family: Menlo, Consolas, monospace; color: #334155; }
.method-ret { color: #16a34a; white-space: nowrap; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.toolbar-right { margin-left: auto; }
.pager { margin-top: 14px; justify-content: flex-end; }
.raw-json { background: #0f172a; color: #d7e3f4; padding: 12px; border-radius: 8px; font-size: 12px; max-height: 460px; overflow: auto; white-space: pre-wrap; }
</style>
