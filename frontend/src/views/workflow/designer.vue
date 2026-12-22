<template>
  <!--
    CMPP 阶段2 工作流可视化设计器 (bpmn-js Modeler)
    开发者: licx 2026-12
    能力: 左侧元素托盘拖拽建模 / 画布缩放撤销重做 / 右侧简易属性面板(名称、flowable:assignee、连线条件)
          / 导入导出 BPMN XML / 保存即部署新版本到 Flowable。
    说明: 本页为「可冒烟可演示」的轻量设计器; 完整属性面板(会签/候选组/监听器等)可后续接入 bpmn-js-properties-panel。
  -->
  <div class="wf-designer">
    <!-- 顶部工具栏 -->
    <div class="wf-toolbar">
      <el-button :icon="ArrowLeft" size="small" @click="goBack">返回列表</el-button>
      <div class="wf-title">
        <span class="t-name">流程设计器</span>
        <el-tag v-if="formKey" size="small" type="info" effect="plain">{{ formKey }}</el-tag>
        <el-tag v-if="loadedVersion" size="small" type="success" effect="plain">v{{ loadedVersion }}</el-tag>
      </div>
      <el-input v-model="formName" placeholder="流程名称" size="small" style="width:170px" />
      <el-input v-model="formKey" placeholder="流程 Key(英文标识)" size="small" style="width:160px" />
      <el-select v-model="boundFormId" placeholder="绑定表单(可选)" size="small" clearable filterable
                 style="width:200px" :loading="binding" @change="onBindForm">
        <el-option v-for="f in formOptions" :key="f.id" :label="`${f.formName} (#${f.id})`" :value="String(f.id)" />
      </el-select>
      <div class="spacer" />
      <el-button size="small" :icon="RefreshLeft" @click="undo">撤销</el-button>
      <el-button size="small" :icon="RefreshRight" @click="redo">重做</el-button>
      <el-button size="small" :icon="ZoomOut" @click="zoom(0.8)">缩小</el-button>
      <el-button size="small" :icon="ZoomIn" @click="zoom(1.2)">放大</el-button>
      <el-button size="small" :icon="FullScreen" @click="fitViewport">适应画布</el-button>
      <el-button size="small" :icon="Upload" @click="triggerImport">导入XML</el-button>
      <el-button size="small" :icon="Document" @click="previewXml">预览XML</el-button>
      <el-button size="small" type="primary" :icon="Check" :loading="saving" @click="saveDeploy">保存并部署</el-button>
      <input ref="fileInputRef" type="file" accept=".xml,.bpmn" style="display:none" @change="onFileChange" />
    </div>

    <div class="wf-body">
      <!-- bpmn-js 画布容器 -->
      <div ref="canvasRef" class="wf-canvas"></div>

      <!-- 右侧属性面板 -->
      <div class="wf-props">
        <div class="props-head">元素属性</div>
        <div v-if="!selected" class="props-empty">
          <el-icon><Pointer /></el-icon>
          <p>点击画布中的节点或连线进行配置</p>
          <p class="hint">从左侧托盘拖拽元素到画布, 双击可编辑名称</p>
        </div>
        <el-form v-else label-width="84px" size="small" class="props-form">
          <el-form-item label="元素类型">
            <el-tag size="small">{{ selected.type }}</el-tag>
          </el-form-item>
          <el-form-item label="元素ID">
            <el-input :model-value="selected.id" readonly />
          </el-form-item>
          <el-form-item label="名称">
            <el-input v-model="selected.name" placeholder="节点名称" @input="updateName" />
          </el-form-item>

          <!-- 用户任务: 办理人 / 候选组 / 会签 / 监听器 (阶段3 设计器增强) -->
          <template v-if="selected.type === 'bpmn:UserTask'">
            <el-form-item label="办理人">
              <el-input v-model="selected.assignee" placeholder="${assignee}" @input="updateAssignee" />
            </el-form-item>
            <el-form-item label="候选组">
              <el-input v-model="selected.candidateGroups" placeholder="如 dept_manager,hr" @input="updateCandidateGroups" />
            </el-form-item>
            <div class="props-tip">
              办理人 <code>${assignee}</code> 为当前登录用户; 候选组为逗号分隔的组 ID, 待办按组认领。
            </div>

            <el-form-item label="会签方式">
              <el-select v-model="selected.miType" style="width:100%" @change="updateMultiInstance">
                <el-option label="单实例(不签)" value="none" />
                <el-option label="并行会签(同时审批)" value="parallel" />
                <el-option label="顺序会签(依次审批)" value="sequential" />
              </el-select>
            </el-form-item>
            <template v-if="selected.miType !== 'none'">
              <el-form-item label="集合变量">
                <el-input v-model="selected.collection" placeholder="如 assigneeList" @change="updateMultiInstance" />
              </el-form-item>
              <el-form-item label="元素变量">
                <el-input v-model="selected.elementVariable" placeholder="如 assignee" @change="updateMultiInstance" />
              </el-form-item>
              <el-form-item label="完成条件">
                <el-input v-model="selected.completionCondition" type="textarea" :rows="2"
                          placeholder="如 ${nrOfCompletedInstances/nrOfInstances >= 0.5}" @change="updateMultiInstance" />
              </el-form-item>
              <div class="props-tip">并行/顺序会签生成 <code>multiInstanceLoopCharacteristics</code>; 集合变量需在发起时传入。</div>
            </template>

            <el-form-item label="任务监听器">
              <div class="listener-box">
                <div v-for="(l, i) in selected.listeners" :key="i" class="listener-row">
                  <el-select v-model="l.event" size="small" style="width:84px" @change="onListenerChange">
                    <el-option label="create" value="create" />
                    <el-option label="complete" value="complete" />
                    <el-option label="assignment" value="assignment" />
                    <el-option label="delete" value="delete" />
                  </el-select>
                  <el-select v-model="l.kind" size="small" style="width:104px" @change="onListenerChange">
                    <el-option label="委托表达式" value="delegateExpression" />
                    <el-option label="Java类" value="class" />
                    <el-option label="表达式" value="expression" />
                  </el-select>
                  <el-input v-model="l.value" size="small" placeholder="${myListener}" @change="onListenerChange" />
                  <el-button link type="danger" size="small" @click="removeListener(i)">删</el-button>
                </div>
                <el-button size="small" plain style="width:100%" @click="addListener">+ 添加监听器</el-button>
              </div>
            </el-form-item>
          </template>

          <!-- 连线: 条件表达式 -->
          <template v-if="selected.type === 'bpmn:SequenceFlow'">
            <el-form-item label="条件表达式">
              <el-input v-model="selected.condition" type="textarea" :rows="3"
                        placeholder="${approved == true}" @input="updateCondition" />
            </el-form-item>
            <div class="props-tip">
              排他网关出线需配置条件, 例如同意 <code>${approved == true}</code>、驳回 <code>${approved == false}</code>;
              无条件的连线作为默认流向。
            </div>
          </template>

          <el-form-item>
            <el-button type="danger" plain size="small" :icon="Delete" @click="removeSelected">删除该元素</el-button>
          </el-form-item>
        </el-form>
      </div>
    </div>

    <!-- XML 预览抽屉 -->
    <el-dialog v-model="xmlDialog" title="BPMN 2.0 XML 预览" width="720px" append-to-body>
      <el-input v-model="xmlPreview" type="textarea" :rows="22" readonly class="xml-area" />
      <template #footer>
        <el-button @click="xmlDialog = false">关闭</el-button>
        <el-button type="primary" @click="copyXml">复制 XML</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, shallowRef, reactive } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowLeft, RefreshLeft, RefreshRight, ZoomIn, ZoomOut, FullScreen,
  Upload, Document, Check, Delete, Pointer
} from '@element-plus/icons-vue'
import BpmnModeler from 'bpmn-js/lib/Modeler'
import 'bpmn-js/dist/assets/diagram-js.css'
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn.css'
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-codes.css'
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-embedded.css'
import { wfDefinitionXml, wfDefinitionList, wfDeploy, wfBindForm } from '@/api/workflow'
import { formPage } from '@/api/business'

// flowable 命名空间最小 moddle 扩展 (阶段3 设计器增强, licx 2026-12):
//  - flowable:assignee / candidateGroups / candidateUsers 办理人与候选组
//  - 多实例(会签) loopCharacteristics 上的 flowable:collection / elementVariable
//  - flowable:taskListener 任务监听器(事件 + delegateExpression/class/expression)
const flowableModdle = {
  name: 'Flowable',
  uri: 'http://flowable.org/bpmn',
  prefix: 'flowable',
  xml: { tagAlias: 'lowerCase' },
  types: [
    {
      name: 'FlowableUserTask',
      extends: ['bpmn:UserTask'],
      properties: [
        { name: 'assignee', isAttr: true, type: 'String' },
        { name: 'candidateGroups', isAttr: true, type: 'String' },
        { name: 'candidateUsers', isAttr: true, type: 'String' },
        // flowable:taskListener 作为 UserTask 多值子元素属性, moddle 自动映射进 extensionElements
        { name: 'taskListener', isMany: true, type: 'TaskListener' }
      ]
    },
    {
      name: 'FlowableMultiInstanceLoopCharacteristics',
      extends: ['bpmn:MultiInstanceLoopCharacteristics'],
      properties: [
        { name: 'collection', isAttr: true, type: 'String' },
        { name: 'elementVariable', isAttr: true, type: 'String' }
      ]
    },
    {
      // 独立扩展元素: 用 superClass 继承 moddle 内置 Element(不能 extends bpmn:BaseElement, 后者是 trait)
      name: 'TaskListener',
      superClass: ['Element'],
      meta: { allowedIn: ['bpmn:UserTask'] },
      properties: [
        { name: 'event', isAttr: true, type: 'String' },
        { name: 'delegateExpression', isAttr: true, type: 'String' },
        { name: 'class', isAttr: true, type: 'String' },
        { name: 'expression', isAttr: true, type: 'String' }
      ]
    }
  ]
}

// 新建流程时的最小空白模板(开始 -> 用户任务 -> 结束)
const BLANK_XML = `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:flowable="http://flowable.org/bpmn"
             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
             targetNamespace="http://cmpp.com/workflow">
  <process id="new_process" name="新建审批流程" isExecutable="true">
    <startEvent id="start" name="发起"/>
    <sequenceFlow id="f1" sourceRef="start" targetRef="task1"/>
    <userTask id="task1" name="审批节点" flowable:assignee="\${assignee}"/>
    <sequenceFlow id="f2" sourceRef="task1" targetRef="end"/>
    <endEvent id="end" name="结束"/>
  </process>
</definitions>`

const route = useRoute()
const router = useRouter()
const canvasRef = ref<HTMLDivElement>()
const fileInputRef = ref<HTMLInputElement>()
const modeler = shallowRef<BpmnModeler | null>(null)
const saving = ref(false)
const loadedVersion = ref<number | string>('')
const formName = ref('')
const formKey = ref('')
const xmlDialog = ref(false)
const xmlPreview = ref('')

// 当前选中元素(响应式快照); element 引用单独保存供 modeling API 使用
interface ListenerRow { event: string; kind: string; value: string }
const selected = reactive<{
  id: string; type: string; name: string; assignee: string; candidateGroups: string
  condition: string
  miType: 'none' | 'parallel' | 'sequential'
  collection: string; elementVariable: string; completionCondition: string
  listeners: ListenerRow[]
}>({
  id: '', type: '', name: '', assignee: '', candidateGroups: '', condition: '',
  miType: 'none', collection: '', elementVariable: '', completionCondition: '', listeners: []
})
let selectedElement: any = null

// 绑定表单(设计器顶部下拉, 阶段3 设计器增强)
const formOptions = ref<any[]>([])
const boundFormId = ref<number | string>('')
const binding = ref(false)

const goBack = () => router.push('/workflow/definition')

const readSelected = (el: any) => {
  if (!el) {
    selectedElement = null
    Object.assign(selected, {
      id: '', type: '', name: '', assignee: '', candidateGroups: '', condition: '',
      miType: 'none', collection: '', elementVariable: '', completionCondition: '', listeners: []
    })
    return
  }
  selectedElement = el
  const bo = el.businessObject
  selected.id = bo.id || ''
  selected.type = bo.$type || ''
  selected.name = bo.name || ''
  selected.assignee = bo.get ? (bo.get('flowable:assignee') || '') : (bo.assignee || '')
  selected.candidateGroups = bo.get ? (bo.get('flowable:candidateGroups') || '') : ''
  const cond = bo.conditionExpression
  selected.condition = cond && cond.body ? cond.body : ''
  // 会签(多实例): bpmn:MultiInstanceLoopCharacteristics
  const lc = bo.loopCharacteristics
  if (lc && lc.$type === 'bpmn:MultiInstanceLoopCharacteristics') {
    selected.miType = lc.isSequential ? 'sequential' : 'parallel'
    selected.collection = lc.get ? (lc.get('flowable:collection') || '') : ''
    selected.elementVariable = lc.get ? (lc.get('flowable:elementVariable') || '') : ''
    selected.completionCondition = lc.completionCondition && lc.completionCondition.body ? lc.completionCondition.body : ''
  } else {
    selected.miType = 'none'; selected.collection = ''; selected.elementVariable = ''; selected.completionCondition = ''
  }
  // 任务监听器: 解析后位于 extensionElements.values(flowable:TaskListener); 兼容 bo.taskListener 便捷属性
  const tlFromExt = (bo.extensionElements && bo.extensionElements.values ? bo.extensionElements.values : [])
    .filter((v: any) => v.$type === 'flowable:TaskListener')
  const tlFromProp: any[] = bo.taskListener || (bo.get ? bo.get('flowable:taskListener') : null) || []
  const tlList = tlFromExt.length ? tlFromExt : tlFromProp
  selected.listeners = tlList.map((v: any) => ({
    event: v.event || 'create',
    kind: v.delegateExpression ? 'delegateExpression' : (v.class ? 'class' : 'expression'),
    value: v.delegateExpression || v.class || v.expression || ''
  }))
}

const updateName = () => {
  if (!selectedElement) return
  modeler.value?.get('modeling').updateProperties(selectedElement, { name: selected.name })
}
const updateAssignee = () => {
  if (!selectedElement) return
  // 注册 flowable moddle 后, 带前缀属性可正确写入并序列化为 flowable:assignee
  modeler.value?.get('modeling').updateProperties(selectedElement, { 'flowable:assignee': selected.assignee })
}
const updateCondition = () => {
  if (!selectedElement) return
  const modeling = modeler.value?.get('modeling')
  const moddle = modeler.value?.get('moddle')
  const bo = selectedElement.businessObject
  const body = selected.condition.trim()
  const expr = body ? moddle.create('bpmn:FormalExpression', { body }) : undefined
  modeling.updateModdleProperties(selectedElement, bo, { conditionExpression: expr })
}
// 候选组: 写入 flowable:candidateGroups(逗号分隔, 如 dept_manager,hr)
const updateCandidateGroups = () => {
  if (!selectedElement) return
  modeler.value?.get('modeling').updateProperties(selectedElement, {
    'flowable:candidateGroups': selected.candidateGroups.trim() || undefined
  })
}

// 会签(多实例): none=单实例; parallel=并行会签; sequential=顺序会签
const updateMultiInstance = () => {
  if (!selectedElement) return
  const modeling = modeler.value?.get('modeling')
  const moddle = modeler.value?.get('moddle')
  const bo = selectedElement.businessObject
  if (selected.miType === 'none') {
    modeling.updateModdleProperties(selectedElement, bo, { loopCharacteristics: undefined })
    return
  }
  const isSequential = selected.miType === 'sequential'
  const completion = selected.completionCondition.trim()
    ? moddle.create('bpmn:FormalExpression', { body: selected.completionCondition.trim() })
    : undefined
  let lc = bo.loopCharacteristics
  if (!lc || lc.$type !== 'bpmn:MultiInstanceLoopCharacteristics') {
    lc = moddle.create('bpmn:MultiInstanceLoopCharacteristics', { isSequential, completionCondition: completion })
    modeling.updateModdleProperties(selectedElement, bo, { loopCharacteristics: lc })
  } else {
    modeling.updateModdleProperties(selectedElement, lc, { isSequential, completionCondition: completion })
  }
  // flowable 扩展属性(集合变量 / 元素变量)
  modeling.updateModdleProperties(selectedElement, lc, {
    'flowable:collection': selected.collection.trim() || undefined,
    'flowable:elementVariable': selected.elementVariable.trim() || undefined
  })
}

// 任务监听器: 以 selected.listeners 重建 extensionElements 中的 flowable:taskListener
const syncListeners = () => {
  if (!selectedElement) return
  const modeling = modeler.value?.get('modeling')
  const moddle = modeler.value?.get('moddle')
  const bo = selectedElement.businessObject
  // 声明为 UserTask 的 flowable:taskListener 多值属性, moddle 自动序列化进 extensionElements
  const created = selected.listeners
    .filter((l) => l.value.trim())
    .map((l) => {
      const attrs: Record<string, string> = { event: l.event || 'create' }
      if (l.kind === 'delegateExpression') attrs.delegateExpression = l.value.trim()
      else if (l.kind === 'class') attrs.class = l.value.trim()
      else attrs.expression = l.value.trim()
      return moddle.create('flowable:TaskListener', attrs) // 类型名 TaskListener(flowable 命名空间)
    })
  modeling.updateModdleProperties(selectedElement, bo, { taskListener: created })
}
const addListener = () => selected.listeners.push({ event: 'create', kind: 'delegateExpression', value: '' })
const removeListener = (i: number) => { selected.listeners.splice(i, 1); syncListeners() }
const onListenerChange = () => syncListeners()

// 绑定表单: 设计器顶部下拉, 调 PUT /workflow/definitions/{key}/binding
const loadFormOptions = async () => {
  try {
    const res = await formPage({ pageNum: 1, pageSize: 200 })
    formOptions.value = res.data?.records || []
  } catch {
    formOptions.value = []
  }
}
const onBindForm = async (formId: any) => {
  if (!formKey.value) return
  binding.value = true
  try {
    await wfBindForm(formKey.value, { formId: formId === '' || formId === null ? null : formId })
    ElMessage.success(formId ? `已绑定表单 #${formId}` : '已解除表单绑定')
  } catch (e: any) {
    ElMessage.error('绑定失败: ' + (e?.message || e))
  } finally {
    binding.value = false
  }
}

const removeSelected = () => {
  if (!selectedElement) return
  modeler.value?.get('modeling').removeElements([selectedElement])
  readSelected(null)
}

const zoom = (factor: number) => modeler.value?.get('canvas').zoom(factor)
const fitViewport = () => modeler.value?.get('canvas').zoom('fit-viewport')
const undo = () => modeler.value?.get('commandStack').undo()
const redo = () => modeler.value?.get('commandStack').redo()

const importXml = async (xml: string) => {
  try {
    await modeler.value?.importXML(xml)
    fitViewport()
  } catch (e: any) {
    const raw = String(e?.message || e)
    // bpmn-js 要求 XML 至少包含一个 BPMNDiagram 图形段; 旧系统自研流程 XML / 手写无坐标 XML 会命中此分支
    if (raw.includes('no diagram to display')) {
      ElMessage.error('该 BPMN XML 缺少图形坐标段(BPMNDI)，无法在画布渲染；请使用带坐标的标准 BPMN 文件，或在设计器中重新绘制后保存。')
    } else {
      ElMessage.error('XML 解析失败: ' + raw)
    }
  }
}

const loadByKey = async (key: string) => {
  try {
    const res = await wfDefinitionList()
    const list = res.data || []
    const ext = list.find((d: any) => d.processKey === key)
    if (ext?.processDefId) {
      const xmlRes = await wfDefinitionXml(ext.processDefId)
      await importXml(xmlRes.data)
      formName.value = ext.processName || ''
      formKey.value = key
      loadedVersion.value = ext.version || ''
      boundFormId.value = ext.formId ? String(ext.formId) : ''
      ElMessage.success(`已加载流程 ${key} v${ext.version}`)
      return
    }
    ElMessage.warning('未找到已部署流程, 已载入空白模板')
  } catch (e) {
    ElMessage.warning('加载已有流程失败, 已载入空白模板')
  }
  formKey.value = key
  await importXml(BLANK_XML)
}

const triggerImport = () => fileInputRef.value?.click()
const onFileChange = (e: Event) => {
  const file = (e.target as HTMLInputElement).files?.[0]
  if (!file) return
  const reader = new FileReader()
  reader.onload = () => importXml(String(reader.result || ''))
  reader.readAsText(file)
  ;(e.target as HTMLInputElement).value = ''
}

const previewXml = async () => {
  const { xml } = await modeler.value!.saveXML({ format: true })
  xmlPreview.value = xml
  xmlDialog.value = true
}
const copyXml = async () => {
  try {
    await navigator.clipboard.writeText(xmlPreview.value)
    ElMessage.success('XML 已复制到剪贴板')
  } catch {
    ElMessage.warning('复制失败, 请手动选择文本复制')
  }
}

const saveDeploy = async () => {
  if (!formKey.value.trim()) {
    ElMessage.warning('请填写流程 Key')
    return
  }
  if (!formName.value.trim()) {
    ElMessage.warning('请填写流程名称')
    return
  }
  saving.value = true
  try {
    const { xml } = await modeler.value!.saveXML({ format: true })
    const res = await wfDeploy({ name: formName.value.trim(), key: formKey.value.trim(), xml })
    ElMessage.success(`部署成功, 新版本 v${res.data?.version || ''}`)
    await ElMessageBox.confirm('流程已保存并部署, 是否返回流程定义列表?', '保存成功', {
      confirmButtonText: '返回列表', cancelButtonText: '继续编辑', type: 'success'
    }).then(() => router.push('/workflow/definition')).catch(() => {})
  } catch (e: any) {
    if (e === 'cancel') return
    ElMessage.error('部署失败: ' + (e?.message || e))
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  loadFormOptions()
  const modelerInstance = new BpmnModeler({
    container: canvasRef.value,
    moddleExtensions: { flowable: flowableModdle }
  })
  modeler.value = modelerInstance
  // 选中元素变化 -> 刷新右侧属性面板
  modelerInstance.get('eventBus').on('selection.changed', (e: any) => {
    const el = e.newSelection && e.newSelection[0]
    readSelected(el)
  })

  const key = route.params.key ? String(route.params.key) : ''
  if (key) {
    await loadByKey(key)
  } else {
    formName.value = '新建审批流程'
    formKey.value = 'new_process'
    await importXml(BLANK_XML)
  }
})

onBeforeUnmount(() => {
  modeler.value?.destroy()
  modeler.value = null
})
</script>

<style scoped>
.wf-designer { display: flex; flex-direction: column; height: calc(100vh - 118px); min-height: 560px; }
.wf-toolbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 8px 12px; background: #fff; border: 1px solid #e5e7eb; border-radius: 10px; margin-bottom: 10px; }
.wf-title { display: flex; align-items: center; gap: 8px; font-weight: 600; color: #1e293b; margin-right: 4px; }
.wf-title .t-name { font-size: 15px; }
.spacer { flex: 1; }
.wf-body { flex: 1; display: flex; gap: 10px; min-height: 0; }
.wf-canvas { flex: 1; background: #f8fafc; border: 1px solid #e5e7eb; border-radius: 10px; overflow: hidden; }
.wf-canvas :deep(.djs-container) { height: 100%; }
.wf-props { width: 308px; background: #fff; border: 1px solid #e5e7eb; border-radius: 10px; display: flex; flex-direction: column; overflow: hidden; }
.props-head { padding: 10px 14px; font-weight: 600; color: #1e293b; border-bottom: 1px solid #f1f5f9; background: #f8fafc; }
.props-empty { padding: 28px 18px; text-align: center; color: #94a3b8; }
.props-empty .el-icon { font-size: 30px; margin-bottom: 8px; }
.props-empty p { margin: 4px 0; font-size: 13px; }
.props-empty .hint { font-size: 12px; color: #cbd5e1; }
.props-form { padding: 14px 12px; overflow-y: auto; }
.props-tip { font-size: 12px; color: #94a3b8; line-height: 1.6; margin: -4px 0 12px 84px; }
.props-tip code { background: #f1f5f9; padding: 1px 5px; border-radius: 4px; color: #2563eb; }
.xml-area :deep(textarea) { font-family: ui-monospace, Menlo, Consolas, monospace; font-size: 12px; }
.listener-box { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.listener-row { display: flex; align-items: center; gap: 4px; }
.listener-row .el-input { flex: 1; min-width: 0; }
</style>
