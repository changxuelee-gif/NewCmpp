<template>
  <!-- 运行时门户递归菜单节点(阶段15 对齐旧 runtime accordion 树): 有 children 渲染子菜单, 否则渲染菜单项 -->
  <el-sub-menu v-if="hasChildren" :index="groupIndex">
    <template #title>
      <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
      <span :title="menu.tooltip || title">{{ title }}</span>
    </template>
    <PortalMenuTree
      v-for="(child, i) in menu.children"
      :key="child.key || child.url || child.title || child.text || i"
      :menu="child"
    />
  </el-sub-menu>
  <el-menu-item v-else :index="leafIndex">
    <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
    <span :title="menu.tooltip || title">{{ title }}</span>
  </el-menu-item>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { PortalMenu } from '@/api/portal'
import { menuTitle, menuTarget } from '@/api/portal'

// 递归菜单渲染(licx 2026-12 阶段15): 纯展示, 点击由外层 el-menu @select 统一按 index 反查菜单对象
const props = defineProps<{ menu: PortalMenu }>()

const title = computed(() => menuTitle(props.menu))
const hasChildren = computed(() => !!(props.menu.children && props.menu.children.length))
// 分组节点 index 仅用于展开, 加前缀避免与叶子 path 冲突
const groupIndex = computed(() => `group-${menuTarget(props.menu) || title.value}`)
const leafIndex = computed(() => menuTarget(props.menu) || `leaf-${title.value}`)
</script>
