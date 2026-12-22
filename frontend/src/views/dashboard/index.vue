<template>
  <div>
    <div class="page-card" style="margin-bottom:16px;background:linear-gradient(120deg,#13294b,#0e7490);color:#fff;border:none">
      <h2 style="margin:0 0 8px;font-size:22px">你好，{{ userStore.userInfo?.cnName || userStore.userInfo?.username || '管理员' }} 👋</h2>
      <p style="margin:0;opacity:.85;font-size:13px;line-height:1.8">
        欢迎使用 CMPP 内容管理与动态发布平台全新重构版（阶段 1 – 10e 已交付，阶段11 总验收通过）。已完整落地节点（类租户）隔离与设计时 / 运行时双态，覆盖表单引擎、Flowable 工作流、脚本沙箱、动态发布、资源、搜索、订阅、开放接口、调度监控、站内消息、节点物理环境与旧库迁移。
      </p>
    </div>

    <div class="stat-grid">
      <div class="stat-card stat-blue">
        <div class="stat-label">系统用户</div>
        <div class="stat-value">{{ stats.user }}</div>
        <el-icon class="stat-icon"><User /></el-icon>
      </div>
      <div class="stat-card stat-cyan">
        <div class="stat-label">表单定义</div>
        <div class="stat-value">{{ stats.form }}</div>
        <el-icon class="stat-icon"><Tickets /></el-icon>
      </div>
      <div class="stat-card stat-violet">
        <div class="stat-label">内容条目</div>
        <div class="stat-value">{{ stats.content }}</div>
        <el-icon class="stat-icon"><Document /></el-icon>
      </div>
      <div class="stat-card stat-green">
        <div class="stat-label">资源文件</div>
        <div class="stat-value">{{ stats.resource }}</div>
        <el-icon class="stat-icon"><FolderOpened /></el-icon>
      </div>
    </div>

    <div class="page-card">
      <h3 style="margin:0 0 14px">快捷入口</h3>
      <el-space wrap>
        <el-button type="primary" @click="$router.push('/system/user')">用户管理</el-button>
        <el-button @click="$router.push('/system/role')">角色管理</el-button>
        <el-button @click="$router.push('/system/node')">频道节点</el-button>
        <el-button @click="$router.push('/form')">表单引擎</el-button>
        <el-button @click="$router.push('/content')">内容管理</el-button>
      </el-space>
      <el-divider />
      <p style="color:#64748b;font-size:13px;line-height:1.9;margin:0">
        已交付（阶段 1 – 10e）：Spring Boot 3 + MyBatis-Plus + Sa-Token + Redis + Flyway + Vue3/TS/Element Plus 模块化单体；
        可视化表单引擎、Flowable 7 工作流（会签/委派/转办/旧实例迁移）、Rhino 脚本沙箱、FreeMarker 动态发布、
        资源上传、本地 + Solr 搜索、数据订阅、开放接口、调度监控、站内消息、节点物理环境/动态数据源，以及节点设计时 / 运行时双态门户与 12 个旧库迁移器。<br />
        生产窗口待办：旧独立服务灰度下线（#40）、NoSQL/CmppRT 远程物理拓扑验证（#49）、Sa-Token 会话切 Redis、旧用户节点授权补录；详见工程 README 第十一节与《阶段11-交付验收报告》。
      </p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, onMounted } from 'vue'
import { useUserStore } from '@/stores/user'
import { userPage } from '@/api/system'
import { formPage, contentPage, resourcePage } from '@/api/business'

// 工作台 (licx 2026-12)
const userStore = useUserStore()
const stats = reactive({ user: 0, form: 0, content: 0, resource: 0 })

onMounted(async () => {
  // 各统计接口仅取 total, 失败静默为 0
  const safe = (p: Promise<unknown>) =>
    p.then((r: any) => r.data?.total ?? 0).catch(() => 0)
  const [u, f, c, r] = await Promise.all([
    safe(userPage({ pageNum: 1, pageSize: 1 })),
    safe(formPage({ pageNum: 1, pageSize: 1 })),
    safe(contentPage({ pageNum: 1, pageSize: 1 })),
    safe(resourcePage({ pageNum: 1, pageSize: 1 }))
  ])
  stats.user = u
  stats.form = f
  stats.content = c
  stats.resource = r
})
</script>
