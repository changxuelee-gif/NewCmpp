<template>
  <!--
    设计时配置弹窗(阶段16 对齐旧 cmpp_web index.ftl 的 developMenuConfig)
    老系统卡片「设计时配置」: 仅一个 welcomeUrl, develop/developMgr!readDevelopConfig/writeDevelopConfig。
    新系统落 sys_node.develop_welcome_url(V25 迁移), 经 GET/PUT /system/nodes 读写。
    与运行时配置(node_portal_config.welcomeUrl)职责分离: 前者是设计时外壳默认欢迎页, 后者是运行时门户欢迎页。
    开发者: licx 2026-12
  -->
  <el-dialog
    :model-value="visible"
    :title="`设计时配置 · ${node?.nodeName || ''}`"
    width="600px"
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:visible', v)"
  >
    <div v-loading="loading">
      <el-form label-width="104px">
        <el-form-item label="欢迎页 URL">
          <el-input v-model="welcomeUrl" placeholder="设计时工作台默认欢迎页(内部路径或外部 http(s) 地址)" clearable />
        </el-form-item>
        <div class="tip">
          对齐旧系统设计时外壳 develop/index.ftl 的 welcomeUrl：进入该节点「设计时」后，工作台默认展示此欢迎页；留空则使用系统内置设计时工作台。
        </div>
      </el-form>
    </div>
    <template #footer>
      <el-button @click="emit('update:visible', false)">关闭</el-button>
      <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { nodeUpdate } from '@/api/system'

const props = defineProps<{
  visible: boolean
  node?: Record<string, any> | null
}>()
const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'saved'): void
}>()

const loading = ref(false)
const saving = ref(false)
const welcomeUrl = ref('')

// 打开时直接用卡片行已携带的 developWelcomeUrl(父组件打开前会拉详情); 若无则空
watch(() => props.visible, (v) => {
  if (v) welcomeUrl.value = props.node?.developWelcomeUrl || ''
})

const onSave = async () => {
  if (!props.node?.id) return
  saving.value = true
  try {
    // updateById 仅更新非 null 字段, 只提交 id + developWelcomeUrl 不会清空其他列
    await nodeUpdate({ id: props.node.id, developWelcomeUrl: welcomeUrl.value || null })
    ElMessage.success('设计时配置已保存')
    emit('update:visible', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.tip {
  margin: -6px 0 0 104px;
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.7;
}
</style>
