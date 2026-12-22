<template>
  <div class="debug-page">
    <el-row :gutter="14">
      <!-- 左: 编辑与参数 -->
      <el-col :span="13">
        <el-card shadow="never" class="glass-card">
          <template #header><span class="card-title">脚本调试台</span></template>
          <el-form label-width="84px">
            <el-form-item label="选择脚本">
              <el-select v-model="scriptId" filterable clearable placeholder="选择已保存脚本(留空则用下方临时源码)" style="width: 100%" @change="onSelectScript">
                <el-option v-for="s in scriptOptions" :key="s.id" :label="`${s.scriptCode} (v${s.currentVersion || 0})`" :value="s.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="超时(ms)">
              <el-input-number v-model="timeoutMs" :min="500" :max="30000" :step="500" />
            </el-form-item>
            <el-form-item label="入参 JSON">
              <textarea v-model="paramsJson" class="mini-area" spellcheck="false" placeholder='{"name":"CMPP","id":1}' />
            </el-form-item>
            <el-form-item label="脚本源码">
              <textarea v-model="code" class="code-area" spellcheck="false" placeholder="// 临时脚本; 选择上方脚本后自动载入"></textarea>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :icon="VideoPlay" :loading="running" @click="run">运行(沙箱)</el-button>
              <el-button :icon="Delete" @click="clearAll">清空</el-button>
              <span class="hint">沙箱: 类白名单 + 指令计数超时 + 独立 Scope, 危险调用将被拦截</span>
            </el-form-item>
          </el-form>
        </el-card>
      </el-col>

      <!-- 右: 结果与历史 -->
      <el-col :span="11">
        <el-card shadow="never" class="glass-card result-card">
          <template #header>
            <div class="result-head">
              <span class="card-title">执行结果</span>
              <el-tag v-if="lastResult" :type="statusType(lastResult.status)" size="small">{{ statusText(lastResult.status) }}</el-tag>
              <span v-if="lastResult" class="cost">耗时 {{ lastResult.costMs }} ms</span>
            </div>
          </template>
          <div v-if="lastResult">
            <div class="result-block">
              <div class="block-label">返回值</div>
              <pre class="out-box result-out">{{ lastResult.resultText || '(无返回值)' }}</pre>
            </div>
            <div class="result-block">
              <div class="block-label">控制台输出</div>
              <pre class="out-box">{{ lastResult.stdoutText || '(无输出)' }}</pre>
            </div>
            <div class="result-block" v-if="lastResult.errorMessage">
              <div class="block-label error-label">异常信息</div>
              <pre class="out-box error-box">{{ lastResult.errorMessage }}</pre>
            </div>
          </div>
          <el-empty v-else description="点击运行后在此展示结果" />
        </el-card>

        <el-card shadow="never" class="glass-card history-card">
          <template #header>
            <div class="result-head">
              <span class="card-title">执行历史</span>
              <el-button link type="primary" size="small" @click="loadLogs">刷新</el-button>
            </div>
          </template>
          <el-table :data="logs" size="small" stripe max-height="300">
            <el-table-column prop="createTime" label="时间" width="150">
              <template #default="{ row }">{{ fmtTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column prop="scriptCode" label="脚本" min-width="130" show-overflow-tooltip />
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag size="small" :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="costMs" label="耗时ms" width="80" align="right" />
            <el-table-column prop="operatorName" label="操作人" width="90" />
          </el-table>
          <el-pagination
            small layout="prev, pager, next" :total="logTotal" :current-page="logPage" :page-size="10"
            @current-change="(p) => { logPage = p; loadLogs() }" style="margin-top: 8px; justify-content: flex-end"
          />
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { VideoPlay, Delete } from '@element-plus/icons-vue'
import { scriptDefPage, scriptDefDetail, scriptExecDebug, scriptExecLogs } from '@/api/script'

const route = useRoute()
const scriptOptions = ref<any[]>([])
const scriptId = ref<number | string | undefined>(undefined)
const code = ref('')
const paramsJson = ref('{\n  "name": "CMPP"\n}')
const timeoutMs = ref(5000)
const running = ref(false)
const lastResult = ref<any>(null)

const logs = ref<any[]>([])
const logTotal = ref(0)
const logPage = ref(1)

const loadScripts = async () => {
  const res = await scriptDefPage({ pageNum: 1, pageSize: 200 })
  scriptOptions.value = res.data.records || []
}
const onSelectScript = async (id: any) => {
  if (!id) return
  const res = await scriptDefDetail(id)
  code.value = res.data.content || ''
}

const run = async () => {
  if (!scriptId.value && !code.value.trim()) {
    ElMessage.warning('请选择脚本或填写临时源码')
    return
  }
  running.value = true
  try {
    const res = await scriptExecDebug({
      scriptId: scriptId.value || undefined,
      code: scriptId.value ? undefined : code.value,
      paramsJson: paramsJson.value || undefined,
      timeoutMs: timeoutMs.value,
      triggerType: 'DEBUG'
    })
    lastResult.value = res.data
    if (res.data.status === 'SUCCESS') {
      ElMessage.success('执行成功')
    } else {
      ElMessage.error('执行失败: ' + (res.data.errorMessage || res.data.status))
    }
    loadLogs()
  } finally {
    running.value = false
  }
}
const clearAll = () => { code.value = ''; paramsJson.value = ''; lastResult.value = null }

const loadLogs = async () => {
  const res = await scriptExecLogs({ pageNum: logPage.value, pageSize: 10 })
  logs.value = res.data.records || []
  logTotal.value = Number(res.data.total || 0)
}

const statusType = (s: string) => (s === 'SUCCESS' ? 'success' : s === 'TIMEOUT' ? 'warning' : 'danger')
const statusText = (s: string) => (s === 'SUCCESS' ? '成功' : s === 'TIMEOUT' ? '超时' : '失败')
const fmtTime = (t: string) => (t ? t.replace('T', ' ').slice(0, 19) : '')

onMounted(async () => {
  await loadScripts()
  loadLogs()
  const qid = route.query.scriptId
  if (qid) {
    scriptId.value = String(qid)
    await onSelectScript(scriptId.value)
  }
})
</script>

<style scoped>
.debug-page { padding: 16px; }
.glass-card { border-radius: 14px; border: 1px solid rgba(64, 158, 255, 0.12); margin-bottom: 14px; }
.card-title { font-weight: 600; color: #1f2d3d; }
.code-area {
  width: 100%; min-height: 260px; resize: vertical; border: 1px solid #dcdfe6; border-radius: 8px;
  background: #0f172a; color: #e2e8f0; padding: 12px; font-family: Menlo, Consolas, monospace; font-size: 13px; line-height: 1.7;
}
.mini-area {
  width: 100%; min-height: 90px; resize: vertical; border: 1px solid #dcdfe6; border-radius: 8px;
  padding: 8px 10px; font-family: Menlo, Consolas, monospace; font-size: 12px;
}
.hint { color: #909399; font-size: 12px; margin-left: 10px; }
.result-head { display: flex; align-items: center; gap: 12px; }
.cost { color: #909399; font-size: 12px; }
.result-block { margin-bottom: 12px; }
.block-label { font-size: 12px; color: #606266; margin-bottom: 4px; font-weight: 600; }
.error-label { color: #f56c6c; }
.out-box {
  background: #0f172a; color: #d7e3f4; padding: 10px; border-radius: 8px; font-size: 12px;
  max-height: 200px; overflow: auto; white-space: pre-wrap; word-break: break-all; margin: 0;
}
.result-out { color: #86efac; }
.error-box { color: #fca5a5; }
.history-card { margin-bottom: 0; }
</style>
