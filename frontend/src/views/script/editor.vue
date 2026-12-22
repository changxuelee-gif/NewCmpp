<template>
  <div class="editor-page">
    <el-card shadow="never" class="glass-card">
      <div class="editor-head">
        <el-button :icon="Back" @click="$router.back()">返回</el-button>
        <span class="title">{{ form.id ? '编辑脚本' : '新建脚本' }}</span>
        <div class="head-actions">
          <el-button :icon="Clock" @click="openVersions" v-if="form.id">版本历史</el-button>
          <el-button type="success" :icon="VideoPlay" @click="saveAndDebug">保存并调试</el-button>
          <el-button type="primary" :icon="Check" :loading="saving" @click="save(false)">保存</el-button>
        </div>
      </div>

      <el-form :model="form" label-width="92px" class="meta-form">
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="脚本编码" required>
              <el-input v-model="form.scriptCode" placeholder="如 common.openAuth" :disabled="!!form.id" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="脚本名称" required>
              <el-input v-model="form.scriptName" placeholder="如 开放接口授权" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="脚本类型">
              <el-select v-model="form.scriptType" style="width: 100%">
                <el-option v-for="t in typeOptions" :key="t.value" :label="t.label" :value="t.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="业务分类">
              <el-input v-model="form.category" placeholder="如 公共/流程/接口" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="状态">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="变更说明">
              <el-input v-model="form.changeNote" placeholder="本次保存的变更说明" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="脚本说明">
          <el-input v-model="form.description" type="textarea" :rows="2" placeholder="脚本用途、入参、返回值说明" />
        </el-form-item>
      </el-form>

      <div class="code-wrap">
        <div class="code-bar">
          <span class="code-lang">JavaScript (Rhino 沙箱)</span>
          <span class="code-tip">可用全局: params / dataPool / console / out / log / string / util / json / date / db</span>
        </div>
        <textarea
          v-model="form.content"
          class="code-area"
          spellcheck="false"
          placeholder="// 在此编写 JavaScript 脚本&#10;// 示例:&#10;// log.info('hello', params);&#10;// var r = string.trim(params.name || 'world');&#10;// return json.stringify({ ok: true, name: r });"
        ></textarea>
      </div>
    </el-card>

    <!-- 版本历史抽屉 -->
    <el-drawer v-model="versionDrawer" title="版本历史" size="560px">
      <el-timeline>
        <el-timeline-item v-for="v in versions" :key="v.id" :timestamp="fmtTime(v.createTime)" placement="top">
          <div class="ver-head">
            <el-tag size="small" type="success">v{{ v.versionNo }}</el-tag>
            <span class="ver-note">{{ v.changeNote || '保存' }}</span>
            <el-button link type="primary" size="small" @click="rollback(v)">回滚</el-button>
          </div>
          <pre class="ver-code">{{ v.content }}</pre>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-if="!versions.length" description="暂无版本" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Check, Clock, VideoPlay } from '@element-plus/icons-vue'
import { scriptDefDetail, scriptDefSave, scriptDefVersions, scriptDefRollback } from '@/api/script'

const route = useRoute()
const router = useRouter()

const typeOptions = [
  { value: 'common', label: '公共脚本' }, { value: 'form', label: '表单脚本' }, { value: 'list', label: '列表脚本' },
  { value: 'interf', label: '接口脚本' }, { value: 'interf_template', label: '接口模板' }, { value: 'subscribe', label: '订阅脚本' },
  { value: 'task', label: '任务脚本' }, { value: 'sysMenu', label: '系统菜单' }, { value: 'runtimeConfig', label: '运行时配置' },
  { value: 'dynPage', label: '动态页面' }, { value: 'dynPage_template', label: '动态页模板' },
  { value: 'dynPagePlus', label: '动态页面Plus' }, { value: 'dynPagePlus_template', label: 'Plus模板' },
  { value: 'process', label: '流程脚本' }, { value: 'process_exception', label: '流程异常' }, { value: 'other', label: '其他' }
]

const saving = ref(false)
const form = reactive<any>({
  id: undefined, scriptCode: '', scriptName: '', scriptType: 'common', category: '',
  description: '', content: '', status: 0, changeNote: ''
})

const versionDrawer = ref(false)
const versions = ref<any[]>([])

const load = async () => {
  const id = route.params.id
  if (id) {
    const res = await scriptDefDetail(id)
    Object.assign(form, res.data)
  }
}

const save = async (thenDebug: boolean) => {
  if (!form.scriptCode || !form.scriptName) {
    ElMessage.warning('请填写脚本编码与名称')
    return
  }
  saving.value = true
  try {
    const res = await scriptDefSave({ ...form })
    const newId = res.data
    form.id = newId
    ElMessage.success('保存成功')
    if (thenDebug) {
      router.push({ path: '/script/debug', query: { scriptId: String(newId) } })
    }
  } finally {
    saving.value = false
  }
}
const saveAndDebug = () => save(true)

const openVersions = async () => {
  versionDrawer.value = true
  const res = await scriptDefVersions(form.id)
  versions.value = res.data || []
}
const rollback = async (v: any) => {
  await ElMessageBox.confirm(`确认回滚到 v${v.versionNo}?`, '版本回滚', { type: 'warning' })
  await scriptDefRollback(form.id, v.versionNo, `回滚到 v${v.versionNo}`)
  ElMessage.success('已生成回滚新版本')
  versionDrawer.value = false
  await load()
}

const fmtTime = (t: string) => (t ? t.replace('T', ' ').slice(0, 19) : '')

onMounted(load)
</script>

<style scoped>
.editor-page { padding: 16px; }
.glass-card { border-radius: 14px; border: 1px solid rgba(64, 158, 255, 0.12); }
.editor-head { display: flex; align-items: center; gap: 12px; margin-bottom: 16px; }
.editor-head .title { font-size: 17px; font-weight: 600; color: #1f2d3d; flex: 1; }
.head-actions { display: flex; gap: 10px; }
.meta-form { margin-bottom: 8px; }
.code-wrap { border: 1px solid #dcdfe6; border-radius: 10px; overflow: hidden; }
.code-bar {
  display: flex; justify-content: space-between; align-items: center;
  background: #1e293b; color: #cbd5e1; padding: 8px 14px; font-size: 12px;
}
.code-lang { color: #7dd3fc; font-weight: 600; }
.code-tip { color: #94a3b8; }
.code-area {
  width: 100%; min-height: 420px; resize: vertical; border: none; outline: none;
  background: #0f172a; color: #e2e8f0; padding: 14px; font-family: 'Menlo','Consolas',monospace;
  font-size: 13px; line-height: 1.7; tab-size: 2;
}
.ver-head { display: flex; align-items: center; gap: 10px; margin-bottom: 6px; }
.ver-note { color: #606266; font-size: 13px; flex: 1; }
.ver-code {
  background: #0f172a; color: #d7e3f4; padding: 10px; border-radius: 8px;
  font-size: 12px; max-height: 220px; overflow: auto; white-space: pre-wrap; word-break: break-all;
}
</style>
