<template>
  <div class="designer-page">
    <!-- 顶部工具栏 -->
    <div class="designer-header">
      <div class="dh-left">
        <el-button size="small" :icon="Back" @click="goBack">返回</el-button>
        <el-input v-model="formName" class="name-input" size="small" placeholder="表单名称" />
        <el-tag v-if="formStatus === 1" type="success" effect="light" size="small">已发布 v{{ formVersion }}</el-tag>
        <el-tag v-else type="info" effect="light" size="small">草稿 v{{ formVersion }}</el-tag>
      </div>
      <div class="dh-right">
        <el-button size="small" :icon="Download" @click="exportJson">导出JSON</el-button>
        <el-button size="small" :icon="Upload" @click="triggerImport">导入JSON</el-button>
        <input ref="fileInputRef" type="file" accept=".json,application/json" style="display:none" @change="onImportFile" />
        <el-button size="small" :icon="View" @click="goPreview">预览填报</el-button>
        <el-button size="small" :icon="Document" :loading="saving" @click="onSave(false)">保存草稿</el-button>
        <el-button size="small" type="primary" :icon="Promotion" :loading="publishing" @click="onSave(true)">保存并发布</el-button>
      </div>
    </div>

    <div class="designer-body">
      <!-- 左: 控件库 -->
      <div class="panel palette">
        <div class="panel-title">控件库</div>
        <div class="palette-grid">
          <div v-for="c in controlTypes" :key="c.type" class="palette-item" @click="addField(c.type)">
            <el-icon><component :is="c.icon" /></el-icon>
            <span>{{ c.label }}</span>
          </div>
        </div>
        <div class="palette-tip">点击控件添加到画布末尾，可拖拽排序</div>
      </div>

      <!-- 中: 画布 -->
      <div class="panel canvas">
        <div class="panel-title">表单画布（{{ fields.length }} 个字段）</div>
        <div class="canvas-list" @dragover.prevent="onDragOver" @drop.prevent="onDrop">
          <div v-if="fields.length === 0" class="canvas-empty">
            <el-icon size="40"><Tickets /></el-icon>
            <p>从左侧点击控件开始设计表单</p>
          </div>
          <div
            v-for="(f, idx) in fields"
            :key="f._uid"
            class="field-card"
            :class="{ active: selectedUid === f._uid }"
            draggable="true"
            @click="selectedUid = f._uid"
            @dragstart="onDragStart(idx)"
            @dragend="dragIndex = -1"
          >
            <div class="fc-handle" title="拖拽排序">⋮⋮</div>
            <div class="fc-body">
              <div class="fc-label">
                <span v-if="f.required" class="req">*</span>{{ f.label || '未命名字段' }}
                <el-tag size="small" effect="plain" class="fc-type">{{ typeLabel(f.type) }}</el-tag>
              </div>
              <div class="fc-key">field: {{ f.field }}</div>
              <div v-if="f.placeholder" class="fc-ph">占位提示：{{ f.placeholder }}</div>
              <div v-if="['select','radio','checkbox'].includes(f.type)" class="fc-opts">
                选项：{{ (f.options || []).map(o => o.label).join('、') || '未配置' }}
              </div>
            </div>
            <div class="fc-actions">
              <el-button link size="small" :disabled="idx === 0" @click.stop="move(idx, -1)">上移</el-button>
              <el-button link size="small" :disabled="idx === fields.length - 1" @click.stop="move(idx, 1)">下移</el-button>
              <el-button link size="small" type="danger" @click.stop="removeField(idx)">删除</el-button>
            </div>
          </div>
        </div>
      </div>

      <!-- 右: 属性面板 -->
      <div class="panel props">
        <div class="panel-title">属性配置</div>
        <div v-if="!selected" class="props-empty">
          <p>点击画布中的字段进行配置</p>
          <el-divider />
          <el-form label-width="84px" size="small">
            <el-form-item label="表单名称">
              <el-input v-model="formName" />
            </el-form-item>
            <el-form-item label="标签宽度">
              <el-input v-model="labelWidth" placeholder="110px" />
            </el-form-item>
          </el-form>
        </div>
        <el-form v-else label-width="84px" size="small" class="props-form">
          <el-form-item label="字段标签">
            <el-input v-model="selected.label" />
          </el-form-item>
          <el-form-item label="字段Key">
            <el-input v-model="selected.field" placeholder="如 title" />
          </el-form-item>
          <el-form-item label="控件类型">
            <el-select v-model="selected.type" style="width:100%">
              <el-option v-for="c in controlTypes" :key="c.type" :label="c.label" :value="c.type" />
            </el-select>
          </el-form-item>
          <el-form-item label="必填">
            <el-switch v-model="selected.required" />
          </el-form-item>
          <el-form-item label="列表显示">
            <el-switch v-model="selected.listShow" />
          </el-form-item>
          <el-form-item label="可搜索">
            <el-switch v-model="selected.searchable" />
          </el-form-item>
          <el-form-item label="可排序">
            <el-switch v-model="selected.sortable" />
          </el-form-item>
          <el-form-item label="占位提示">
            <el-input v-model="selected.placeholder" :disabled="isChoiceType" />
          </el-form-item>
          <el-form-item label="帮助说明">
            <el-input v-model="selected.help" type="textarea" :rows="2" />
          </el-form-item>

          <template v-if="['input','textarea'].includes(selected.type)">
            <el-form-item label="最大长度">
              <el-input-number v-model="selected.maxLength" :min="1" :max="10000" controls-position="right" style="width:100%" />
            </el-form-item>
            <el-form-item label="默认值">
              <el-input v-model="selected.defaultValue" />
            </el-form-item>
            <el-form-item label="正则校验">
              <el-input v-model="selected.regex" placeholder="可选, 如 ^1[3-9]\\d{9}$" />
            </el-form-item>
          </template>

          <template v-if="selected.type === 'number'">
            <el-form-item label="最小值">
              <el-input-number v-model="selected.min" controls-position="right" style="width:100%" />
            </el-form-item>
            <el-form-item label="最大值">
              <el-input-number v-model="selected.max" controls-position="right" style="width:100%" />
            </el-form-item>
            <el-form-item label="默认值">
              <el-input-number v-model="selected.defaultValue" controls-position="right" style="width:100%" />
            </el-form-item>
          </template>

          <template v-if="selected.type === 'date'">
            <el-form-item label="默认值">
              <el-date-picker v-model="selected.defaultValue" type="date" value-format="YYYY-MM-DD" style="width:100%" />
            </el-form-item>
          </template>

          <template v-if="selected.type === 'datetime'">
            <el-form-item label="默认值">
              <el-date-picker v-model="selected.defaultValue" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" style="width:100%" />
            </el-form-item>
          </template>

          <template v-if="selected.type === 'switch'">
            <el-form-item label="默认开启">
              <el-switch v-model="selected.defaultValue" />
            </el-form-item>
          </template>

          <template v-if="isChoiceType">
            <el-form-item label="选项配置">
              <div class="options-editor">
                <div v-for="(opt, oi) in selected.options" :key="oi" class="opt-row">
                  <el-input v-model="opt.label" placeholder="显示文本" />
                  <el-input v-model="opt.value" placeholder="值" />
                  <el-button link type="danger" :icon="Delete" @click="selected.options.splice(oi,1)" />
                </div>
                <el-button size="small" :icon="Plus" @click="addOption">添加选项</el-button>
              </div>
            </el-form-item>
          </template>
        </el-form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Back, Download, Upload, View, Document, Promotion, Delete, Plus,
  Tickets, EditPen, List, Grid, Calendar, Clock, Switch, Checked, CircleCheck
} from '@element-plus/icons-vue'
import { formGet, formUpdate, formPublish } from '@/api/business'

// 阶段2 可视化表单设计器 (licx 2026-12)
// 设计器产出 configJson: { formName, layout:{labelWidth}, fields:[{field,label,type,required,...}] }
const route = useRoute()
const router = useRouter()
const formId = route.params.id as string

const controlTypes = [
  { type: 'input', label: '单行文本', icon: EditPen },
  { type: 'textarea', label: '多行文本', icon: Document },
  { type: 'number', label: '数字', icon: Grid },
  { type: 'select', label: '下拉选择', icon: List },
  { type: 'radio', label: '单选', icon: CircleCheck },
  { type: 'checkbox', label: '多选', icon: Checked },
  { type: 'date', label: '日期', icon: Calendar },
  { type: 'datetime', label: '日期时间', icon: Clock },
  { type: 'switch', label: '开关', icon: Switch }
]
const typeLabel = (t: string) => controlTypes.find(c => c.type === t)?.label || t

interface FieldDef {
  _uid: string
  field: string
  label: string
  type: string
  required?: boolean
  placeholder?: string
  help?: string
  maxLength?: number
  min?: number
  max?: number
  regex?: string
  defaultValue?: any
  options?: { label: string; value: string }[]
  // 阶段5 列表视图配置: 列表显示 / 可搜索 / 可排序 (licx 2026-12)
  listShow?: boolean
  searchable?: boolean
  sortable?: boolean
}

const fields = ref<FieldDef[]>([])
const selectedUid = ref('')
const formName = ref('')
const labelWidth = ref('110px')
const formVersion = ref(1)
const formStatus = ref(0)
const saving = ref(false)
const publishing = ref(false)
const fileInputRef = ref<HTMLInputElement>()
let uidSeq = 0
const genUid = () => `f_${Date.now().toString(36)}_${uidSeq++}`

const selected = computed<FieldDef | undefined>(() => fields.value.find(f => f._uid === selectedUid.value))
const isChoiceType = computed(() => ['select', 'radio', 'checkbox'].includes(selected.value?.type || ''))

const addField = (type: string) => {
  const seq = fields.value.length + 1
  const f: FieldDef = {
    _uid: genUid(),
    field: `field_${seq}`,
    label: typeLabel(type),
    type,
    required: false,
    listShow: true,
    searchable: false,
    sortable: false,
    placeholder: ['input', 'textarea'].includes(type) ? `请输入${typeLabel(type)}` : '',
    options: ['select', 'radio', 'checkbox'].includes(type) ? [
      { label: '选项一', value: 'option1' },
      { label: '选项二', value: 'option2' }
    ] : undefined,
    defaultValue: type === 'switch' ? false : undefined
  }
  fields.value.push(f)
  selectedUid.value = f._uid
}

const removeField = (idx: number) => {
  const removed = fields.value[idx]
  fields.value.splice(idx, 1)
  if (selectedUid.value === removed._uid) selectedUid.value = ''
}

const move = (idx: number, delta: number) => {
  const target = idx + delta
  if (target < 0 || target >= fields.value.length) return
  const arr = fields.value
  ;[arr[idx], arr[target]] = [arr[target], arr[idx]]
}

// 原生拖拽排序
const dragIndex = ref(-1)
const onDragStart = (idx: number) => { dragIndex.value = idx }
const onDragOver = (e: DragEvent) => { e.preventDefault() }
const onDrop = (e: DragEvent) => {
  e.preventDefault()
  const toIndex = (e.target as HTMLElement).closest('.field-card')
  if (!toIndex || dragIndex.value < 0) return
  const to = Array.from(document.querySelectorAll('.field-card')).indexOf(toIndex as Element)
  if (to < 0 || to === dragIndex.value) return
  const arr = fields.value
  const [moved] = arr.splice(dragIndex.value, 1)
  arr.splice(to, 0, moved)
  dragIndex.value = -1
}

const addOption = () => {
  if (!selected.value) return
  selected.value.options!.push({ label: `选项${selected.value.options!.length + 1}`, value: `option${selected.value.options!.length + 1}` })
}

// 阶段5: 保存时由字段级开关推导 listConfig(搜索/排序/列), 数据列表页据此动态渲染 (licx 2026-12)
const buildConfig = () => {
  const fields = fields.value.map(({ _uid, ...rest }) => rest)
  const searchFields = fields.filter((f: any) => f.searchable).map((f: any) => f.field)
  const sortFields = fields.filter((f: any) => f.sortable).map((f: any) => f.field)
  const columns = fields.filter((f: any) => f.listShow !== false).map((f: any) => f.field)
  return {
    formName: formName.value,
    layout: { columns: 1, labelWidth: labelWidth.value || '110px' },
    fields,
    listConfig: { searchFields, sortFields, columns, pageSize: 20 }
  }
}

const validateBeforeSave = (): boolean => {
  if (!formName.value.trim()) { ElMessage.warning('请填写表单名称'); return false }
  if (fields.value.length === 0) { ElMessage.warning('请至少添加一个字段'); return false }
  const keys = new Set<string>()
  for (const f of fields.value) {
    if (!f.label?.trim()) { ElMessage.warning('存在未填写标签的字段'); return false }
    if (!f.field?.trim()) { ElMessage.warning(`字段「${f.label}」缺少字段Key`); return false }
    if (keys.has(f.field)) { ElMessage.warning(`字段Key重复: ${f.field}`); return false }
    keys.add(f.field)
    if (['select', 'radio', 'checkbox'].includes(f.type) && (!f.options || f.options.length === 0)) {
      ElMessage.warning(`字段「${f.label}」至少需要一个选项`); return false
    }
  }
  return true
}

const onSave = async (publish: boolean) => {
  if (!validateBeforeSave()) return
  const configJson = JSON.stringify(buildConfig())
  if (publish) publishing.value = true; else saving.value = true
  try {
    await formUpdate({ id: formId, formName: formName.value, configJson, status: publish ? 1 : 0 })
    if (publish) {
      const res = await formPublish(formId)
      formVersion.value = res.data
      formStatus.value = 1
      ElMessage.success(`发布成功，当前版本 v${res.data}`)
    } else {
      ElMessage.success('草稿已保存')
    }
  } finally {
    saving.value = false; publishing.value = false
  }
}

const goBack = () => router.push('/form')
const goPreview = () => router.push(`/form/fill/${formId}`)

const exportJson = () => {
  const blob = new Blob([JSON.stringify(buildConfig(), null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url; a.download = `${formName.value || 'form'}.json`; a.click()
  URL.revokeObjectURL(url)
}

const triggerImport = () => fileInputRef.value?.click()
const onImportFile = (e: Event) => {
  const file = (e.target as HTMLInputElement).files?.[0]
  if (!file) return
  const reader = new FileReader()
  reader.onload = () => {
    try {
      const cfg = JSON.parse(String(reader.result))
      formName.value = cfg.formName || formName.value
      labelWidth.value = cfg.layout?.labelWidth || '110px'
      fields.value = (cfg.fields || []).map((f: any) => ({ ...f, _uid: genUid() }))
      ElMessage.success(`已导入 ${fields.value.length} 个字段`)
    } catch { ElMessage.error('JSON 解析失败，请检查文件格式') }
  }
  reader.readAsText(file)
  ;(e.target as HTMLInputElement).value = ''
}

onMounted(async () => {
  const res = await formGet(formId)
  const form = res.data
  formName.value = form.formName
  formVersion.value = form.version || 1
  formStatus.value = form.status || 0
  if (form.configJson) {
    try {
      const cfg = JSON.parse(form.configJson)
      labelWidth.value = cfg.layout?.labelWidth || '110px'
      fields.value = (cfg.fields || []).map((f: any) => ({ ...f, _uid: genUid() }))
    } catch { /* 旧数据非合法 JSON 时从空画布开始 */ }
  }
})
</script>

<style scoped>
.designer-page { display: flex; flex-direction: column; height: calc(100vh - 110px); }
.designer-header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; row-gap: 10px; background: #fff; border-radius: 12px; padding: 10px 16px; margin-bottom: 12px; box-shadow: 0 2px 12px rgba(31,45,61,.06); }
.dh-left { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.name-input { width: 220px; }
.dh-right { display: flex; gap: 8px; flex-wrap: wrap; }
.designer-body { flex: 1; display: flex; gap: 12px; min-height: 0; }
.panel { background: #fff; border-radius: 12px; box-shadow: 0 2px 12px rgba(31,45,61,.06); display: flex; flex-direction: column; min-height: 0; }
.panel-title { font-weight: 600; padding: 14px 16px; border-bottom: 1px solid #f0f2f5; font-size: 14px; }
.palette { width: 188px; flex-shrink: 0; }
.palette-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; padding: 14px; }
.palette-item { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 12px 4px; border: 1px solid #e4e9f0; border-radius: 10px; cursor: pointer; font-size: 12px; color: #475569; transition: all .15s; }
.palette-item:hover { border-color: #2f7bff; color: #2f7bff; background: #f0f6ff; transform: translateY(-1px); }
.palette-tip { padding: 0 14px 14px; font-size: 12px; color: #94a3b8; }
.canvas { flex: 1; min-width: 0; }
.canvas-list { flex: 1; overflow-y: auto; padding: 14px; display: flex; flex-direction: column; gap: 10px; }
.canvas-empty { margin: auto; text-align: center; color: #94a3b8; }
.canvas-empty p { margin-top: 10px; font-size: 13px; }
/* 字段卡片纵向布局: 手柄绝对定位, 内容占满宽度, 操作按钮底部右对齐, 避免窄栏下中文被压成竖排 (licx 2026-12) */
.field-card { position: relative; display: flex; flex-direction: column; gap: 6px; border: 1px solid #e4e9f0; border-radius: 10px; padding: 10px 12px 8px 30px; background: #fbfcfe; cursor: pointer; transition: border-color .15s; }
.field-card.active { border-color: #2f7bff; box-shadow: 0 0 0 2px rgba(47,123,255,.12); background: #f5f9ff; }
.fc-handle { position: absolute; left: 8px; top: 12px; color: #c0c8d4; cursor: grab; letter-spacing: -2px; user-select: none; font-size: 14px; }
.fc-body { width: 100%; min-width: 0; }
.fc-label { font-size: 14px; font-weight: 600; color: #1e293b; display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.req { color: #f56c6c; }
.fc-type { font-weight: 400; }
.fc-key { font-size: 12px; color: #94a3b8; margin-top: 3px; font-family: ui-monospace, monospace; }
.fc-ph, .fc-opts { font-size: 12px; color: #64748b; margin-top: 3px; line-height: 1.5; word-break: break-word; }
.fc-actions { display: flex; justify-content: flex-end; gap: 2px; border-top: 1px dashed #eef2f7; padding-top: 5px; }
.fc-actions .el-button { padding: 2px 6px; }
.props { width: 300px; flex-shrink: 0; }
.props-form { padding: 14px 16px; overflow-y: auto; }
.props-empty { padding: 16px; color: #94a3b8; font-size: 13px; }
.options-editor { width: 100%; display: flex; flex-direction: column; gap: 8px; }
.opt-row { display: flex; gap: 6px; align-items: center; }
</style>
