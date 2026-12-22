<template>
  <el-container class="admin-layout">
    <!-- 深色玻璃侧边栏 -->
    <el-aside :width="collapsed ? '64px' : '232px'" class="admin-sidebar">
      <div class="logo">
        <span class="logo-mark">C</span>
        <span v-show="!collapsed">CMPP 内容平台</span>
      </div>
      <!-- 阶段9b-6b-2: 菜单按 /auth/userinfo 的 permissions 过滤(admin 通配 *); 接口层 @SaCheckPermission 仍为最终防线 -->
      <el-menu v-if="menuReady" :default-active="activeMenu" router :collapse="collapsed" :collapse-transition="false">
        <el-menu-item v-if="hasPerm('dashboard:view')" index="/dashboard">
          <el-icon><Odometer /></el-icon><span>工作台</span>
        </el-menu-item>
        <el-sub-menu v-if="hasAnyPerm(['system:user:list','system:role:list','system:menu:list','system:node:list','system:operlog:list','system:loginlog:list','system:online:list','system:group:list'])" index="system">
          <template #title>
            <el-icon><Setting /></el-icon><span>系统管理</span>
          </template>
          <el-menu-item v-if="hasPerm('system:user:list')" index="/system/user"><el-icon><User /></el-icon><span>用户管理</span></el-menu-item>
          <el-menu-item v-if="hasPerm('system:role:list')" index="/system/role"><el-icon><UserFilled /></el-icon><span>角色管理</span></el-menu-item>
          <el-menu-item v-if="hasPerm('system:menu:list')" index="/system/menu"><el-icon><Menu /></el-icon><span>菜单管理</span></el-menu-item>
          <el-menu-item v-if="hasPerm('system:node:list')" index="/system/node"><el-icon><Connection /></el-icon><span>节点环境</span></el-menu-item>
          <el-menu-item v-if="hasPerm('system:operlog:list')" index="/system/operlog"><el-icon><Document /></el-icon><span>操作日志</span></el-menu-item>
          <el-menu-item v-if="hasPerm('system:loginlog:list')" index="/system/loginlog"><el-icon><Key /></el-icon><span>登录日志</span></el-menu-item>
          <el-menu-item v-if="hasPerm('system:online:list')" index="/system/online"><el-icon><Monitor /></el-icon><span>在线用户</span></el-menu-item>
          <!-- 阶段9b-6b 用户组(对齐旧 cmpp_group/cmpp_user_group) -->
          <el-menu-item v-if="hasPerm('system:group:list')" index="/system/user-group"><el-icon><Avatar /></el-icon><span>用户组管理</span></el-menu-item>
        </el-sub-menu>
        <!-- 阶段9b-6 设计时 -> 运行时门户入口(对齐旧 develop 进入 runtime 命名空间); 业务操作人员入口, 登录即可见, 故置顶级不挂系统管理权限 -->
        <el-menu-item index="/runtime/home">
          <el-icon><Grid /></el-icon><span>运行时门户</span>
        </el-menu-item>
        <el-menu-item v-if="hasPerm('form:def:list')" index="/form">
          <el-icon><Tickets /></el-icon><span>表单引擎</span>
        </el-menu-item>
        <el-menu-item v-if="hasPerm('content:list')" index="/content">
          <el-icon><Document /></el-icon><span>内容管理</span>
        </el-menu-item>
        <el-menu-item v-if="hasPerm('resource:file:list')" index="/resource">
          <el-icon><FolderOpened /></el-icon><span>资源库</span>
        </el-menu-item>
        <el-sub-menu v-if="hasAnyPerm(['workflow:def:list','workflow:task:todo','workflow:instance:list'])" index="workflow">
          <template #title>
            <el-icon><Stamp /></el-icon><span>审核工作流</span>
          </template>
          <el-menu-item v-if="hasPerm('workflow:def:list')" index="/workflow/definition"><el-icon><Share /></el-icon><span>流程定义</span></el-menu-item>
          <el-menu-item v-if="hasPerm('workflow:task:todo')" index="/workflow/todo"><el-icon><Bell /></el-icon><span>待办审批</span></el-menu-item>
          <el-menu-item v-if="hasPerm('workflow:instance:list')" index="/workflow/instance"><el-icon><List /></el-icon><span>流程实例</span></el-menu-item>
          <el-menu-item v-if="hasPerm('workflow:instance:list')" index="/workflow/plugin-status"><el-icon><Monitor /></el-icon><span>插件运行状态</span></el-menu-item>
        </el-sub-menu>
        <el-sub-menu v-if="hasAnyPerm(['publish:page:list','publish:page:manage','publish:monitor:view'])" index="publish">
          <template #title>
            <el-icon><Promotion /></el-icon><span>动态发布</span>
          </template>
          <el-menu-item v-if="hasPerm('publish:page:list')" index="/publish/template"><el-icon><Document /></el-icon><span>模板管理</span></el-menu-item>
          <el-menu-item v-if="hasPerm('publish:page:manage')" index="/publish/page"><el-icon><Files /></el-icon><span>页面管理</span></el-menu-item>
          <el-menu-item v-if="hasPerm('publish:monitor:view')" index="/publish/monitor"><el-icon><DataLine /></el-icon><span>发布监控</span></el-menu-item>
        </el-sub-menu>
        <el-sub-menu v-if="hasAnyPerm(['script:def:list','script:exec:run','script:plugin:list','open:interface:list'])" index="script">
          <template #title>
            <el-icon><Cpu /></el-icon><span>脚本中心</span>
          </template>
          <el-menu-item v-if="hasPerm('script:def:list')" index="/script/index"><el-icon><Document /></el-icon><span>脚本管理</span></el-menu-item>
          <el-menu-item v-if="hasPerm('script:exec:run')" index="/script/debug"><el-icon><VideoPlay /></el-icon><span>脚本调试</span></el-menu-item>
          <el-menu-item v-if="hasPerm('script:plugin:list')" index="/script/plugin"><el-icon><Grid /></el-icon><span>插件中心</span></el-menu-item>
          <el-menu-item v-if="hasPerm('open:interface:list')" index="/openapi/interface"><el-icon><Connection /></el-icon><span>开放接口</span></el-menu-item>
          <el-menu-item v-if="hasPerm('open:interface:list')" index="/openapi/credential"><el-icon><Key /></el-icon><span>应用凭证</span></el-menu-item>
          <el-menu-item v-if="hasPerm('open:interface:list')" index="/openapi/adapter"><el-icon><Switch /></el-icon><span>字段适配器</span></el-menu-item>
          <el-menu-item v-if="hasPerm('open:interface:list')" index="/openapi/dataprovider"><el-icon><Grid /></el-icon><span>数据提供者</span></el-menu-item>
          <el-menu-item v-if="hasPerm('open:interface:list')" index="/openapi/proxy"><el-icon><Promotion /></el-icon><span>服务端代理</span></el-menu-item>
        </el-sub-menu>
        <el-sub-menu v-if="hasAnyPerm(['schedule:task:list','schedule:monitor:view','message:list','sub:source:list'])" index="platform">
          <template #title>
            <el-icon><Tools /></el-icon><span>平台支撑</span>
          </template>
          <el-menu-item v-if="hasPerm('schedule:task:list')" index="/platform/schedule"><el-icon><Timer /></el-icon><span>定时任务</span></el-menu-item>
          <el-menu-item v-if="hasPerm('schedule:monitor:view')" index="/platform/metric"><el-icon><DataLine /></el-icon><span>监控指标</span></el-menu-item>
          <el-menu-item v-if="hasPerm('message:list')" index="/platform/message"><el-icon><Bell /></el-icon><span>站内消息</span></el-menu-item>
          <el-menu-item v-if="hasPerm('sub:source:list')" index="/platform/subscription"><el-icon><Promotion /></el-icon><span>数据订阅</span></el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="admin-header">
        <div style="display:flex;align-items:center;gap:12px">
          <el-icon style="font-size:20px;cursor:pointer;color:#2f7bff" @click="collapsed = !collapsed">
            <Fold v-if="!collapsed" /><Expand v-else />
          </el-icon>
          <span class="header-title">{{ route.meta.title || 'CMPP 内容管理与动态发布平台' }}</span>
        </div>
        <div style="display:flex;align-items:center;gap:14px">
          <el-tag type="success" effect="light" round size="small">阶段9 平台支撑</el-tag>
          <!-- 阶段15: 返回根节点选择页(对齐旧系统根 /index.ftl 节点列表入口) -->
          <el-button size="small" @click="goNodeEntry">
            <el-icon><Grid /></el-icon>节点列表
          </el-button>
          <!-- 阶段9b-6 设计时节点切换器: 对齐旧系统 /develop/index.jhtml?nodeId= 的当前频道上下文 -->
          <el-select
            :model-value="nodeStore.currentNodeId"
            class="node-switcher"
            size="small"
            placeholder="选择节点"
            :loading="nodeSwitching"
            @change="onSwitchNode"
          >
            <el-option
              v-for="o in nodeStore.switchOptions"
              :key="o.value"
              :label="o.label"
              :value="o.value"
            />
          </el-select>
          <!-- 阶段9b-6 进入当前节点的运行时门户(对齐旧 develop -> runtime 双态切换) -->
          <el-button size="small" type="primary" plain @click="goPortal">
            <el-icon><Grid /></el-icon>运行时门户
          </el-button>
          <el-dropdown @command="onCommand">
            <span style="display:flex;align-items:center;gap:8px;cursor:pointer;outline:none">
              <el-avatar :size="32" :src="userStore.userInfo?.avatar">
                {{ avatarText }}
              </el-avatar>
              <span style="font-size:14px;color:#1e293b">
                {{ userStore.userInfo?.cnName || userStore.userInfo?.username || '未登录' }}
              </span>
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="password">
                  <el-icon><Lock /></el-icon>修改密码
                </el-dropdown-item>
                <el-dropdown-item command="logout" divided>
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="admin-main">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </el-main>
    </el-container>

    <!-- 修改密码弹窗 -->
    <el-dialog v-model="pwdDialog.visible" title="修改密码" width="440px">
      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-width="92px">
        <el-form-item label="原密码" prop="oldPassword">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password placeholder="请输入原密码" />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="至少 6 位" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password placeholder="再次输入新密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSaving" @click="onChangePassword">确认修改</el-button>
      </template>
    </el-dialog>
  </el-container>
</template>

<script setup lang="ts">
import { computed, reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { useNodeStore } from '@/stores/node'
import { changePasswordApi } from '@/api/auth'

// 后台主布局 (licx 2026-12)
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const nodeStore = useNodeStore()
const collapsed = ref(false)
const nodeSwitching = ref(false)

// 表单设计器/填报/数据等子页保持"表单引擎"菜单高亮; 工作流三个子页保持对应菜单高亮
const activeMenu = computed(() => {
  if (route.path.startsWith('/form')) return '/form'
  if (route.path.startsWith('/workflow')) return route.path
  return route.path
})
const avatarText = computed(() =>
  (userStore.userInfo?.cnName || userStore.userInfo?.username || 'U').slice(0, 1).toUpperCase()
)

// 阶段9b-6b-2 菜单按权限过滤: admin 通配 "*"; 无 perms 要求的菜单项(如运行时门户)始终可见
const permissions = computed<string[]>(() => userStore.permissions || [])
const menuReady = ref(false)
const hasPerm = (perm?: string) => {
  if (!perm) return true
  return permissions.value.includes('*') || permissions.value.includes(perm)
}
const hasAnyPerm = (perms: string[]) => perms.some((p) => hasPerm(p))

onMounted(async () => {
  if (!userStore.userInfo) {
    try {
      await userStore.fetchUserInfo()
    } catch {
      // 401 拦截器会跳转登录
    }
  }
  // 权限快照就绪后再渲染菜单, 避免首屏全量菜单闪烁
  menuReady.value = true
  // 阶段9b-6 初始化当前节点上下文与切换器选项
  await nodeStore.init()
  // 阶段15: URL ?nodeId= 优先(对齐旧 develop/index.jhtml?nodeId=), 同步后端会话后再渲染
  const qn = route.query.nodeId ? String(route.query.nodeId) : ''
  if (qn && qn !== nodeStore.currentNodeId && nodeStore.switchOptions.some((o) => o.value === qn)) {
    try {
      await nodeStore.switchNode(qn)
    } catch {
      // 无授权/非法节点时保留会话当前节点, 由后端接口兜底鉴权
    }
  }
})

// 切换设计时当前节点: 写后端会话并同步 URL query 后整页刷新, 使各列表按新节点重新加载
// (对齐旧系统切换节点后重新进入 /develop/index.jhtml?nodeId= 的页面级上下文贯穿)
const onSwitchNode = async (nodeId: string | number) => {
  const target = String(nodeId)
  if (target === nodeStore.currentNodeId) return
  nodeSwitching.value = true
  try {
    await nodeStore.switchNode(target)
    ElMessage.success(
      target === '0' ? '已切换到全部节点(管理员视角)' : `已切换到节点: ${nodeStore.currentNode?.nodeName || target}`
    )
    // 同步 URL nodeId, 刷新/分享/新窗口均保持节点上下文
    const href = router.resolve({ path: route.path, query: { ...route.query, nodeId: target } }).href
    window.location.href = href
  } catch (e: any) {
    ElMessage.error(e?.message || '节点切换失败')
  } finally {
    nodeSwitching.value = false
  }
}

// 阶段15: 返回根节点选择页
const goNodeEntry = () => {
  router.push('/nodes')
}

// 阶段9b-6 进入运行时门户(携带当前节点上下文, 对齐旧 /runtime/index.jhtml?nodeId=)
const goPortal = () => {
  router.push({ path: '/runtime/home', query: { nodeId: nodeStore.currentNodeId } })
}

// ---------- 修改密码 ----------
const pwdFormRef = ref<FormInstance>()
const pwdSaving = ref(false)
const pwdDialog = reactive({ visible: false })
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const pwdRules: FormRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '新密码至少 6 位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== pwdForm.newPassword) callback(new Error('两次输入的新密码不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

const openPassword = () => {
  pwdForm.oldPassword = ''
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  pwdDialog.visible = true
}
const onChangePassword = async () => {
  await pwdFormRef.value?.validate()
  pwdSaving.value = true
  try {
    await changePasswordApi({ oldPassword: pwdForm.oldPassword, newPassword: pwdForm.newPassword })
    ElMessage.success('密码修改成功, 其他会话已被下线')
    pwdDialog.visible = false
  } finally {
    pwdSaving.value = false
  }
}

const onCommand = async (command: string) => {
  if (command === 'logout') {
    await userStore.logout()
    router.push('/login')
  } else if (command === 'password') {
    openPassword()
  }
}
</script>

<style scoped>
.node-switcher {
  width: 230px;
}
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.18s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
