<template>
  <div class="page-card">
    <el-alert type="info" :closable="false" show-icon class="mb12">
      <template #title>
        旧 CMPP 工作流迁移归档（阶段6）：旧库 <b>cmpp_wf_process_def</b> 12 套自研图形编排已转换为 BPMN 并归档；
        <b>cmpp_task</b>（477 条 Quartz 风格定时调度）与 <b>cmpp_systask</b>（807 条后台异步任务历史）属于调度/执行记录，
        并非人工审批实例；旧库 <b>cmpp_wf_process_context</b> 为 0 行，无在途审批实例需要迁移。
        旧流程分支条件为占位 UEL，部署后需在设计器中按业务人工映射。
      </template>
    </el-alert>

    <div class="toolbar">
      <el-radio-group v-model="activeTab" @change="loadTab">
        <el-radio-button value="defs">旧流程定义</el-radio-button>
        <el-radio-button value="schedule">定时调度任务</el-radio-button>
        <el-radio-button value="system">后台异步任务</el-radio-button>
        <el-radio-button value="archive">附属表归档</el-radio-button>
      </el-radio-group>
      <div class="spacer" />
      <el-button :icon="Refresh" @click="loadTab">刷新</el-button>
      <el-button type="primary" :icon="Upload" @click="guide.visible = true">迁移操作指引</el-button>
    </div>

    <!-- 旧流程定义 -->
    <el-table v-if="activeTab === 'defs'" :data="defs.list" v-loading="defs.loading" border stripe size="small">
      <el-table-column prop="legacyId" label="旧ID" width="70" align="center" />
      <el-table-column prop="processName" label="流程名称" min-width="160" show-overflow-tooltip />
      <el-table-column prop="processTitle" label="标题" min-width="140" show-overflow-tooltip />
      <el-table-column label="旧状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '在用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="nodeId" label="节点" width="80" align="center" />
      <el-table-column prop="migratedKey" label="迁移Key" width="170" show-overflow-tooltip />
      <el-table-column label="已部署" width="80" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.deployed ? 'success' : 'warning'">{{ row.deployed ? '是' : '否' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="creator" label="创建人" width="100" show-overflow-tooltip />
      <el-table-column prop="recentModifyTime" label="最近修改" width="160" />
      <el-table-column label="操作" width="90" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="previewJson('旧流程画布 JSON', row.rawJson)">画布JSON</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 定时调度任务 -->
    <el-table v-else-if="activeTab === 'schedule'" :data="schedule.list" v-loading="schedule.loading" border stripe size="small">
      <el-table-column prop="legacyId" label="旧ID" width="70" align="center" />
      <el-table-column prop="taskName" label="任务名" min-width="160" show-overflow-tooltip />
      <el-table-column prop="taskGroup" label="分组" width="110" show-overflow-tooltip />
      <el-table-column prop="type" label="类型" width="90" align="center" />
      <el-table-column prop="exp" label="Cron/表达式" width="150" show-overflow-tooltip />
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }"><el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="nextFireTime" label="下次执行" width="160" />
      <el-table-column prop="runCount" label="已执行" width="80" align="center" />
      <el-table-column prop="repeatCount" label="重复次数" width="90" align="center" />
      <el-table-column prop="creator" label="创建人" width="100" />
    </el-table>

    <!-- 后台异步任务 -->
    <el-table v-else-if="activeTab === 'system'" :data="system.list" v-loading="system.loading" border stripe size="small">
      <el-table-column prop="legacyId" label="旧ID" width="70" align="center" />
      <el-table-column prop="taskName" label="任务名" min-width="170" show-overflow-tooltip />
      <el-table-column prop="action" label="动作" width="120" show-overflow-tooltip />
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }"><el-tag size="small" :type="row.status === 1 ? 'success' : row.status === -1 ? 'danger' : 'info'">{{ row.status }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="160" />
      <el-table-column prop="startTime" label="开始时间" width="160" />
      <el-table-column prop="endTime" label="结束时间" width="160" />
      <el-table-column prop="creator" label="创建人" width="100" />
      <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
    </el-table>

    <!-- 附属表归档 -->
    <el-table v-else :data="archive.list" v-loading="archive.loading" border stripe size="small">
      <el-table-column prop="legacyTable" label="来源表" width="200" show-overflow-tooltip />
      <el-table-column prop="legacyId" label="旧主键" width="120" show-overflow-tooltip />
      <el-table-column prop="createTime" label="归档时间" width="170" />
      <el-table-column label="操作" width="100" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="previewJson(`${row.legacyTable}#${row.legacyId}`, row.payloadJson)">查看JSON</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination v-model:current-page="page.num" v-model:page-size="page.size" :total="page.total"
        :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
        @size-change="loadTab" @current-change="loadTab" />
    </div>

    <!-- JSON 预览 -->
    <el-dialog v-model="preview.visible" :title="preview.title" width="720px">
      <pre class="json-pre">{{ preview.text }}</pre>
    </el-dialog>

    <!-- 迁移指引 -->
    <el-dialog v-model="guide.visible" title="旧工作流迁移操作指引" width="760px">
      <el-steps direction="vertical" :active="3" finish-status="success">
        <el-step title="第一步：只读导出旧库" description="在 migration/workflow 目录执行 export_legacy_wf.py，仅 SELECT 旧库 7 张工作流表，产出 legacy_wf_export_*.json。" />
        <el-step title="第二步：导入新系统归档" description="执行 import_legacy_wf.py 登录新系统，把流程定义/调度任务/异步任务/附属表写入阶段6 归档表，幂等可重复执行。" />
        <el-step title="第三步：可选部署 BPMN" description="加 --deploy 同时把阶段3 转换的 migrated_wf_<id>.bpmn20.xml 部署到 Flowable；已部署的同 Key 版本自动跳过。" />
        <el-step title="第四步：人工映射分支条件" description="旧画布分支为占位 UEL，需在流程设计器中按真实业务补全条件表达式、候选组与监听器后再投入使用。" />
      </el-steps>
      <el-divider />
      <div class="cmd-block">
        <div class="cmd-label">① 导出（只读，不写旧库）</div>
        <el-input v-model="cmdExport" type="textarea" :rows="2" readonly class="cmd-input" />
        <el-button size="small" @click="copyCmd(cmdExport)">复制</el-button>
      </div>
      <div class="cmd-block">
        <div class="cmd-label">② 导入并部署 BPMN</div>
        <el-input v-model="cmdImport" type="textarea" :rows="2" readonly class="cmd-input" />
        <el-button size="small" @click="copyCmd(cmdImport)">复制</el-button>
      </div>
      <el-alert type="warning" :closable="false" show-icon class="mt12"
        title="cmpp_task / cmpp_systask 为调度与异步执行历史，迁移后仅作归档查询，不会自动重新触发；如需定时调度能力，在阶段9 平台支撑中重建。" />
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh, Upload } from '@element-plus/icons-vue'
import {
  wfLegacyProcessDefPage, wfLegacySchedulePage, wfLegacySystemPage, wfLegacyArchivePage
} from '@/api/workflow'

// 旧 CMPP 工作流迁移归档浏览 (licx 2026-12 阶段6)
const activeTab = ref('defs')
const page = reactive({ num: 1, size: 10, total: 0 })

const defs = reactive({ list: [] as any[], loading: false })
const schedule = reactive({ list: [] as any[], loading: false })
const system = reactive({ list: [] as any[], loading: false })
const archive = reactive({ list: [] as any[], loading: false })

const loadTab = async () => {
  const q = { pageNum: page.num, pageSize: page.size }
  try {
    if (activeTab.value === 'defs') {
      defs.loading = true
      const res = await wfLegacyProcessDefPage(q)
      defs.list = res.data.records || []; page.total = Number(res.data.total)
    } else if (activeTab.value === 'schedule') {
      schedule.loading = true
      const res = await wfLegacySchedulePage(q)
      schedule.list = res.data.records || []; page.total = Number(res.data.total)
    } else if (activeTab.value === 'system') {
      system.loading = true
      const res = await wfLegacySystemPage(q)
      system.list = res.data.records || []; page.total = Number(res.data.total)
    } else {
      archive.loading = true
      const res = await wfLegacyArchivePage(q)
      archive.list = res.data.records || []; page.total = Number(res.data.total)
    }
  } finally {
    defs.loading = schedule.loading = system.loading = archive.loading = false
  }
}

const preview = reactive({ visible: false, title: '', text: '' })
const previewJson = (title: string, raw: any) => {
  preview.title = title
  try {
    preview.text = typeof raw === 'string' ? JSON.stringify(JSON.parse(raw), null, 2) : JSON.stringify(raw, null, 2)
  } catch {
    preview.text = String(raw ?? '')
  }
  preview.visible = true
}

const guide = reactive({ visible: false })
const cmdExport = ref('python3 migration/workflow/export_legacy_wf.py --host rm-xxx.mysql.rds.aliyuncs.com --port 3306 --user <LEGACY_DB_USER> --password \'***\' --db fmdb --out-dir migration/workflow/output')
const cmdImport = ref('python3 migration/workflow/import_legacy_wf.py --file migration/workflow/output/legacy_wf_export_xxx.json --api-base http://127.0.0.1:8080/api/v1 --login admin --password Admin@123 --deploy --bpmn-dir migration/workflow/output/bpmn')
const copyCmd = async (text: string) => {
  try { await navigator.clipboard.writeText(text); ElMessage.success('已复制') } catch { ElMessage.warning('复制失败, 请手动选择复制') }
}

onMounted(loadTab)
</script>

<style scoped>
.mb12 { margin-bottom: 12px; }
.mt12 { margin-top: 12px; }
.json-pre { max-height: 460px; overflow: auto; background: #0f172a; color: #e2e8f0; border-radius: 8px; padding: 14px; font-size: 12px; line-height: 1.6; white-space: pre-wrap; word-break: break-all; }
.cmd-block { margin-bottom: 12px; }
.cmd-label { font-size: 13px; font-weight: 600; color: #334155; margin-bottom: 6px; }
.cmd-input { margin-bottom: 6px; }
.cmd-input :deep(textarea) { font-family: ui-monospace, Menlo, Consolas, monospace; font-size: 12px; }
</style>
