<template>
  <!--
    发布消息弹窗(阶段16 对齐旧 cmpp_web index.ftl 的 notifyMgr)
    老系统卡片「消息 → 发布消息」: 标题 + 内容 + 隐藏 nodeId, POST runtime/message!send.jhtml。
    新系统复用 platform_message 表与 POST /api/v1/messages(阶段9b-1), 按节点落库, 运行时消息中心可见。
    开发者: licx 2026-12
  -->
  <el-dialog
    :model-value="visible"
    :title="`发布消息 · ${node?.nodeName || ''}`"
    width="460px"
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:visible', v)"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="64px">
      <el-form-item label="标题" prop="title">
        <el-input v-model="form.title" maxlength="120" show-word-limit placeholder="请输入消息标题" />
      </el-form-item>
      <el-form-item label="内容" prop="content">
        <el-input v-model="form.content" type="textarea" :rows="6" maxlength="2000" show-word-limit placeholder="请输入消息内容" />
      </el-form-item>
      <el-form-item label="有效期">
        <el-select v-model="form.expireDays" style="width:100%">
          <el-option :value="0" label="永久有效" />
          <el-option :value="7" label="7 天" />
          <el-option :value="30" label="30 天" />
          <el-option :value="90" label="90 天" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="sending" @click="onSend">发送</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { messageCreate } from '@/api/message'
import { useUserStore } from '@/stores/user'

const props = defineProps<{
  visible: boolean
  node?: Record<string, any> | null
}>()
const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'sent'): void
}>()

const userStore = useUserStore()
const formRef = ref<FormInstance>()
const sending = ref(false)
const form = reactive({ title: '', content: '', expireDays: 0 })

const rules: FormRules = {
  title: [{ required: true, message: '请输入消息标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入消息内容', trigger: 'blur' }]
}

watch(() => props.visible, (v) => {
  if (v) {
    form.title = ''
    form.content = ''
    form.expireDays = 0
  }
})

const onSend = async () => {
  if (!props.node?.id) return
  await formRef.value?.validate()
  sending.value = true
  try {
    await messageCreate({
      title: form.title,
      content: form.content,
      nodeId: props.node.id,
      oldNodeId: props.node.oldId ?? null,
      nodeName: props.node.nodeName || '',
      creator: userStore.userInfo?.cnName || userStore.userInfo?.username || 'admin',
      status: 0,
      source: 'manual',
      expireDays: form.expireDays
    })
    ElMessage.success('消息已发送')
    emit('update:visible', false)
    emit('sent')
  } finally {
    sending.value = false
  }
}
</script>
