<template>
  <div class="page-card fill-page">
    <div class="fill-header">
      <div class="fh-left">
        <el-button :icon="Back" @click="router.back()">返回</el-button>
        <div>
          <h2 class="fill-title">{{ formName || '表单填报' }}</h2>
          <div class="fill-sub">
            <el-tag size="small" :type="formStatus === 1 ? 'success' : 'info'">
              {{ formStatus === 1 ? `已发布 v${formVersion}` : '草稿（预览）' }}
            </el-tag>
            <span class="fill-tip">带 <span class="req">*</span> 为必填项，提交后进入表单数据列表</span>
          </div>
        </div>
      </div>
      <el-button type="primary" :icon="Plus" @click="goData">查看已提交数据</el-button>
    </div>

    <el-alert
      v-if="fieldErrors.length"
      type="error"
      :closable="false"
      class="error-alert"
      title="服务端校验未通过"
    >
      <div v-for="(e, i) in fieldErrors" :key="i">· {{ e.label }}：{{ e.message }}</div>
    </el-alert>

    <el-form
      ref="formRef"
      :model="formData"
      :rules="rules"
      label-width="120px"
      class="fill-form"
      v-loading="loading"
    >
      <el-form-item v-for="f in fields" :key="f.field" :label="f.label" :prop="f.field">
        <!-- 单行文本 -->
        <el-input
          v-if="f.type === 'input'"
          v-model="formData[f.field]"
          :placeholder="f.placeholder || `请输入${f.label}`"
          :maxlength="f.maxLength"
          show-word-limit
          clearable
        />
        <!-- 多行文本 -->
        <el-input
          v-else-if="f.type === 'textarea'"
          v-model="formData[f.field]"
          type="textarea"
          :rows="4"
          :placeholder="f.placeholder || `请输入${f.label}`"
          :maxlength="f.maxLength"
          show-word-limit
        />
        <!-- 数字 -->
        <el-input-number
          v-else-if="f.type === 'number'"
          v-model="formData[f.field]"
          :min="f.min"
          :max="f.max"
          controls-position="right"
          style="width:240px"
        />
        <!-- 下拉选择 -->
        <el-select v-else-if="f.type === 'select'" v-model="formData[f.field]" :placeholder="`请选择${f.label}`" clearable style="width:320px">
          <el-option v-for="o in f.options || []" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <!-- 单选 -->
        <el-radio-group v-else-if="f.type === 'radio'" v-model="formData[f.field]">
          <el-radio v-for="o in f.options || []" :key="o.value" :value="o.value">{{ o.label }}</el-radio>
        </el-radio-group>
        <!-- 多选 -->
        <el-checkbox-group v-else-if="f.type === 'checkbox'" v-model="formData[f.field]">
          <el-checkbox v-for="o in f.options || []" :key="o.value" :value="o.value">{{ o.label }}</el-checkbox>
        </el-checkbox-group>
        <!-- 日期 -->
        <el-date-picker
          v-else-if="f.type === 'date'"
          v-model="formData[f.field]"
          type="date"
          value-format="YYYY-MM-DD"
          :placeholder="`请选择${f.label}`"
          style="width:240px"
        />
        <!-- 日期时间(阶段5 旧库 DATETIME/TIMESTAMP 迁移字段) -->
        <el-date-picker
          v-else-if="f.type === 'datetime'"
          v-model="formData[f.field]"
          type="datetime"
          value-format="YYYY-MM-DD HH:mm:ss"
          :placeholder="`请选择${f.label}`"
          style="width:240px"
        />
        <!-- 开关 -->
        <el-switch v-else-if="f.type === 'switch'" v-model="formData[f.field]" />
        <!-- 兜底: 文本 -->
        <el-input v-else v-model="formData[f.field]" :placeholder="f.placeholder" />

        <div v-if="f.help" class="field-help">{{ f.help }}</div>
      </el-form-item>

      <el-form-item>
        <el-button type="primary" :loading="submitting" @click="onSubmit">提交表单</el-button>
        <el-button @click="onReset">重置</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Plus } from '@element-plus/icons-vue'
import { formGet, formSubmitData } from '@/api/business'

// 阶段2 动态表单填报 (licx 2026-12)
const route = useRoute()
const router = useRouter()
const formId = route.params.id as string

const loading = ref(false)
const submitting = ref(false)
const formName = ref('')
const formVersion = ref(1)
const formStatus = ref(0)
const fields = ref<any[]>([])
const formRef = ref<FormInstance>()
const formData = reactive<Record<string, any>>({})
const fieldErrors = ref<any[]>([])

const initFormData = () => {
  Object.keys(formData).forEach(k => delete formData[k])
  fields.value.forEach(f => {
    if (f.type === 'checkbox') formData[f.field] = Array.isArray(f.defaultValue) ? [...f.defaultValue] : []
    else if (f.type === 'switch') formData[f.field] = !!f.defaultValue
    else if (f.type === 'number') formData[f.field] = f.defaultValue ?? undefined
    else formData[f.field] = f.defaultValue ?? ''
  })
}

const rules = computed<FormRules>(() => {
  const r: FormRules = {}
  fields.value.forEach(f => {
    const arr: any[] = []
    if (f.required) {
      const trigger = ['select', 'radio', 'checkbox', 'date', 'datetime'].includes(f.type) ? 'change' : 'blur'
      arr.push({ required: true, message: `请填写${f.label}`, trigger })
    }
    if (f.type === 'input' && f.maxLength) {
      arr.push({ max: Number(f.maxLength), message: `长度不能超过 ${f.maxLength} 个字符`, trigger: 'blur' })
    }
    if (arr.length) r[f.field] = arr
  })
  return r
})

const onSubmit = async () => {
  fieldErrors.value = []
  await formRef.value?.validate()
  submitting.value = true
  try {
    await formSubmitData({ formId, dataJson: JSON.stringify(formData) })
    ElMessage.success('提交成功')
    formRef.value?.resetFields()
    initFormData()
  } catch (e: any) {
    // 后端字段级校验错误(20005)
    if (e?.bizData && Array.isArray(e.bizData)) fieldErrors.value = e.bizData
  } finally {
    submitting.value = false
  }
}

const onReset = () => {
  formRef.value?.resetFields()
  initFormData()
  fieldErrors.value = []
}

const goData = () => router.push(`/form/data/${formId}`)

onMounted(async () => {
  loading.value = true
  try {
    const res = await formGet(formId)
    const form = res.data
    formName.value = form.formName
    formVersion.value = form.version || 1
    formStatus.value = form.status || 0
    if (form.configJson) {
      const cfg = JSON.parse(form.configJson)
      fields.value = cfg.fields || []
    }
    initFormData()
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.fill-page { max-width: 920px; }
.fill-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 18px; }
.fh-left { display: flex; align-items: center; gap: 14px; }
.fill-title { margin: 0; font-size: 18px; color: #1e293b; }
.fill-sub { display: flex; align-items: center; gap: 10px; margin-top: 6px; }
.fill-tip { font-size: 12px; color: #94a3b8; }
.req { color: #f56c6c; }
.error-alert { margin-bottom: 16px; }
.fill-form { max-width: 760px; }
.field-help { font-size: 12px; color: #94a3b8; line-height: 1.5; margin-top: 4px; }
</style>
