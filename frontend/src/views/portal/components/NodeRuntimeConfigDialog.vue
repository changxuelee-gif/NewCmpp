<template>
  <!--
    运行时配置弹窗(阶段16 对齐旧 cmpp_web index.ftl 的 menuConfig)
    老系统卡片「运行时配置」: welcomeUrl / menuConfig / headInject / bodyInject / changelogInject,
    保存 runtime/rtMgr!writeRuntimeConfig.jhtml, 预览 runtime/index!preview.jhtml。
    新系统复用 node_portal_config 表与 /system/node-portal 接口(阶段9b-6/15), 字段一一对应:
      welcomeUrl / menuJson / headInject / bodyInject / changelogJson。
    开发者: licx 2026-12
  -->
  <el-dialog
    :model-value="visible"
    :title="`运行时配置 · ${node?.nodeName || ''}（${node?.nodeCode || node?.id || ''}）`"
    width="760px"
    top="5vh"
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:visible', v)"
    @closed="onClosed"
  >
    <div v-loading="loading" class="rt-form">
      <el-form label-width="118px" class="rt-form-el">
        <el-form-item label="欢迎页 URL">
          <el-input v-model="form.welcomeUrl" placeholder="内部路径(如 /runtime/home)或外部 http(s) 地址" />
        </el-form-item>
        <el-form-item label="菜单配置">
          <div class="menu-toolbar">
            <el-button size="small" @click="insertTpl('old')">插入老系统 topBar+accordion 模板</el-button>
            <el-button size="small" @click="insertTpl('flat')">插入扁平数组模板</el-button>
            <span class="menu-hint">支持老结构 {topBar,accordion} 或扁平数组；保存后运行时即时生效</span>
          </div>
          <el-input v-model="form.menuJson" type="textarea" :rows="13" class="code-area"
            placeholder='{"topBar":{"children":[]},"accordion":[]}' />
        </el-form-item>
        <el-form-item label="head 注入">
          <el-input v-model="form.headInject" type="textarea" :rows="3" class="code-area" placeholder="注入到运行时 &lt;head&gt; 的 style/link 片段" />
        </el-form-item>
        <el-form-item label="body 注入">
          <el-input v-model="form.bodyInject" type="textarea" :rows="4" class="code-area" placeholder="注入到运行时 &lt;body&gt; 的 HTML/script 片段" />
        </el-form-item>
        <el-form-item label="changelog 注入">
          <el-input v-model="form.changelogJson" type="textarea" :rows="3" class="code-area" placeholder="更新日志内容(JSON 或 HTML 片段), 对齐旧 changelogInject" />
        </el-form-item>
      </el-form>
    </div>

    <template #footer>
      <el-button @click="emit('update:visible', false)">关闭</el-button>
      <el-button @click="onPreview">预览运行时</el-button>
      <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getNodePortalApi, saveNodePortalApi } from '@/api/portal'

const props = defineProps<{
  visible: boolean
  /** 节点行(至少 id/nodeCode/nodeName) */
  node?: Record<string, any> | null
}>()
const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'saved'): void
}>()

const loading = ref(false)
const saving = ref(false)
const form = reactive({
  welcomeUrl: '', menuJson: '', headInject: '', bodyInject: '', changelogJson: '', status: 0, remark: ''
})

// 老系统 index.ftl 隐藏域 txtMenuConfigTpl 的样例(topBar + accordion)
const OLD_TPL = `{
  "topBar": {
    "children": [
      { "text": "工具栏按钮一", "blank": false, "tooltip": "", "url": "" },
      { "text": "工具栏按钮二", "blank": true, "tooltip": "", "url": "" }
    ]
  },
  "accordion": [
    {
      "title": "菜单分类一",
      "tooltip": "",
      "children": [
        { "text": "菜单一", "blank": false, "tooltip": "这里输入功能提示", "url": "" },
        { "text": "菜单二", "blank": false, "tooltip": "", "url": "xlist!render.jhtml?nodeId=16&formId=149&listId=255" }
      ]
    }
  ]
}`
const FLAT_TPL = `[
  { "key": "workbench", "title": "运行工作台", "icon": "HomeFilled", "path": "/runtime/home" },
  { "key": "form-fill", "title": "表单填报", "icon": "EditPen", "path": "/runtime/form" },
  { "key": "todo", "title": "待办任务", "icon": "Bell", "path": "/runtime/todo" },
  { "key": "message", "title": "消息中心", "icon": "ChatDotRound", "path": "/runtime/message" },
  { "key": "search", "title": "运行时搜索", "icon": "Search", "path": "/runtime/search" },
  { "key": "page", "title": "自定义页面", "icon": "Document", "path": "/runtime/page" }
]`

watch(() => props.visible, async (v) => {
  if (!v || !props.node?.id) return
  loading.value = true
  try {
    const res: any = await getNodePortalApi(props.node.id)
    const cfg = res.data || {}
    form.welcomeUrl = cfg.welcomeUrl || ''
    form.menuJson = cfg.menuJson || ''
    form.headInject = cfg.headInject || ''
    form.bodyInject = cfg.bodyInject || ''
    form.changelogJson = cfg.changelogJson || ''
    form.status = cfg.status ?? 0
    form.remark = cfg.remark || ''
    // 阶段17: 无配置节点回显为空(运行时左侧严格按 menuJson 渲染, 不再内存兜底默认菜单);
    // 管理员可点上方「插入模板」一键填入老结构/扁平数组模板, 保存后运行时即时生效
  } finally {
    loading.value = false
  }
})

const insertTpl = (kind: 'old' | 'flat') => {
  form.menuJson = kind === 'old' ? OLD_TPL : FLAT_TPL
  ElMessage.info(kind === 'old' ? '已插入老系统 topBar+accordion 模板，请替换为真实链接' : '已插入扁平数组模板')
}

const onSave = async () => {
  if (!props.node?.id) return
  // 菜单 JSON 合法性校验(空串允许, 表示清空走默认)
  if (form.menuJson && form.menuJson.trim()) {
    try { JSON.parse(form.menuJson) } catch (e: any) {
      ElMessage.error('菜单配置 JSON 非法: ' + e.message)
      return
    }
  }
  saving.value = true
  try {
    await saveNodePortalApi({
      nodeId: props.node.id,
      nodeCode: props.node.nodeCode,
      welcomeUrl: form.welcomeUrl,
      menuJson: form.menuJson,
      headInject: form.headInject,
      bodyInject: form.bodyInject,
      changelogJson: form.changelogJson,
      status: form.status,
      remark: form.remark
    })
    ElMessage.success('运行时配置已保存（运行时即时生效）')
    emit('update:visible', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}

// 老系统「预览」是 POST 表单新窗口打开 runtime/index!preview.jhtml;
// 新系统运行时门户本身即按当前配置渲染, 直接新窗口打开 /runtime/home?nodeId= 作为预览。
const onPreview = () => {
  if (!props.node?.id) return
  const href = `${window.location.origin}/runtime/home?nodeId=${encodeURIComponent(props.node.id)}`
  window.open(href, '_blank', 'noopener')
}

const onClosed = () => {
  form.welcomeUrl = ''
  form.menuJson = ''
  form.headInject = ''
  form.bodyInject = ''
  form.changelogJson = ''
}
</script>

<style scoped>
.menu-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}
.menu-hint {
  font-size: 12px;
  color: #94a3b8;
}
.code-area :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12.5px;
}
</style>
