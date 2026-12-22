<template>
  <div class="login-bg">
    <div class="glass-card login-card">
      <h1 class="login-title">CMPP 内容管理平台</h1>
      <p class="login-sub">内容管理 · 表单引擎 · 动态发布 · 全新重构版</p>

      <el-form ref="formRef" :model="form" :rules="rules" size="large" @keyup.enter="onSubmit">
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="请输入账号" :prefix-icon="User" clearable />
        </el-form-item>
        <el-form-item prop="password">
          <el-input v-model="form.password" type="password" placeholder="请输入密码" :prefix-icon="Lock" show-password />
        </el-form-item>
        <el-form-item prop="captchaCode">
          <div style="display:flex;gap:10px;width:100%">
            <el-input v-model="form.captchaCode" placeholder="验证码" :prefix-icon="Key" style="flex:1" />
            <img
              v-if="captchaImg"
              :src="captchaImg"
              title="点击刷新验证码"
              @click="loadCaptcha"
              style="height:40px;width:120px;border-radius:8px;cursor:pointer;border:1px solid rgba(255,255,255,.25);object-fit:cover"
            />
          </div>
        </el-form-item>
        <el-button type="primary" class="login-btn" :loading="loading" @click="onSubmit">登 录</el-button>
      </el-form>

      <div class="login-tip">默认账号 admin / Admin@123（首次登录后请修改密码）</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { User, Lock, Key } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { getCaptchaApi } from '@/api/auth'

// 登录页 (licx 2026-12)
const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const captchaImg = ref('')
const form = reactive({
  username: 'admin',
  password: 'Admin@123',
  captchaKey: '',
  captchaCode: ''
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
  captchaCode: [{ required: true, message: '请输入验证码', trigger: 'blur' }]
}

const loadCaptcha = async () => {
  try {
    const res = await getCaptchaApi()
    form.captchaKey = res.data.captchaKey
    captchaImg.value = res.data.imgBase64
  } catch {
    // 后端未启动时静默, 登录时会再次提示
  }
}

const onSubmit = async () => {
  await formRef.value?.validate()
  loading.value = true
  try {
    await userStore.login(form.username, form.password, form.captchaKey, form.captchaCode)
    ElMessage.success('登录成功, 欢迎回来')
    // 阶段15: 优先回跳登录前目标(如 /nodes、/runtime/home?nodeId=), 默认进入节点选择页(对齐旧根入口)
    const redirect = route.query.redirect
    const safeRedirect =
      typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')
        ? redirect
        : '/nodes'
    router.push(safeRedirect)
  } catch {
    // 登录失败刷新验证码并清空输入
    form.captchaCode = ''
    loadCaptcha()
  } finally {
    loading.value = false
  }
}

onMounted(loadCaptcha)
</script>
