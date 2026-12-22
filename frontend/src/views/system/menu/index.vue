<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="keyword" placeholder="菜单名称 / 权限标识 / 路由" clearable style="width:260px" @keyup.enter="filterTree" />
      <el-button type="primary" :icon="Search" @click="filterTree">查询</el-button>
      <el-button :icon="Refresh" @click="resetFilter">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate(null)">新增菜单</el-button>
    </div>

    <el-table :data="treeData" v-loading="loading" row-key="id" border stripe default-expand-all
              :tree-props="{ children: 'children' }" :expand-row-keys="expandedKeys">
      <el-table-column prop="menuName" label="菜单名称" min-width="200" show-overflow-tooltip />
      <el-table-column label="类型" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="typeTag(row.menuType)" size="small">{{ typeText(row.menuType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="icon" label="图标" width="90" align="center">
        <template #default="{ row }">
          <el-icon v-if="row.icon"><component :is="row.icon" /></el-icon>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column prop="path" label="路由路径" min-width="150" show-overflow-tooltip />
      <el-table-column prop="component" label="前端组件" min-width="170" show-overflow-tooltip />
      <el-table-column prop="perms" label="权限标识" min-width="170" show-overflow-tooltip>
        <template #default="{ row }">
          <code v-if="row.perms" class="perm-code">{{ row.perms }}</code>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column prop="sortNo" label="排序" width="70" align="center" />
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'" size="small">
            {{ row.status === 0 ? '正常' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="210" align="center" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openCreate(row)">新增子级</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 新增 / 编辑菜单 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑菜单' : '新增菜单'" width="620px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="上级菜单">
          <el-select v-model="form.parentId" placeholder="顶级菜单(不选即为根)" clearable style="width:100%">
            <el-option v-for="m in parentOptions" :key="m.id" :label="m.label" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="菜单类型" prop="menuType">
          <el-radio-group v-model="form.menuType">
            <el-radio value="M">目录</el-radio>
            <el-radio value="C">菜单</el-radio>
            <el-radio value="F">按钮</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="菜单名称" prop="menuName">
          <el-input v-model="form.menuName" placeholder="如 用户管理" />
        </el-form-item>
        <el-form-item label="图标">
          <el-input v-model="form.icon" placeholder="Element Plus 图标名, 如 User" />
        </el-form-item>
        <el-form-item v-if="form.menuType !== 'F'" label="路由路径">
          <el-input v-model="form.path" placeholder="如 /system/user" />
        </el-form-item>
        <el-form-item v-if="form.menuType !== 'F'" label="前端组件">
          <el-input v-model="form.component" placeholder="如 system/user/index" />
        </el-form-item>
        <el-form-item label="权限标识">
          <el-input v-model="form.perms" placeholder="如 system:user:list (按钮必填)" />
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortNo" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="是否显示">
          <el-switch v-model="form.visible" :active-value="0" :inactive-value="1" active-text="显示" inactive-text="隐藏" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="正常" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { menuList, menuCreate, menuUpdate, menuDelete } from '@/api/system'

// 菜单管理 (licx 2026-12 阶段4)
const loading = ref(false)
const allList = ref<any[]>([])
const treeData = ref<any[]>([])
const keyword = ref('')
const expandedKeys = ref<(number | string)[]>([])

const typeText = (t: string) => ({ M: '目录', C: '菜单', F: '按钮' } as Record<string, string>)[t] || t
const typeTag = (t: string) => ({ M: 'warning', C: 'primary', F: 'info' } as Record<string, string>)[t] || ''

/** 平铺列表 -> 树形 */
const buildTree = (list: any[]) => {
  const map = new Map<string, any>()
  const roots: any[] = []
  list.forEach((m) => map.set(String(m.id), { ...m, children: [] }))
  map.forEach((node) => {
    // 雪花 ID 为 19 位字符串, 严禁 Number() 转换(超出 JS 安全整数会丢末位精度), 全程字符串比较
    const pid = node.parentId == null ? '0' : String(node.parentId)
    if (pid && pid !== '0' && map.has(pid)) {
      map.get(pid).children.push(node)
    } else {
      roots.push(node)
    }
  })
  const sortRec = (nodes: any[]) => {
    nodes.sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
    nodes.forEach((n) => n.children?.length && sortRec(n.children))
  }
  sortRec(roots)
  return roots
}

const loadData = async () => {
  loading.value = true
  try {
    const res = await menuList()
    allList.value = res.data || []
    // 后端返回平铺列表, 前端按 parentId 组树后交给 el-table 树形展示
    treeData.value = buildTree(allList.value)
    expandedKeys.value = allList.value.map((m) => m.id)
  } finally {
    loading.value = false
  }
}

/** 关键字过滤: 命中节点及其祖先链保留 */
const filterTree = () => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) {
    treeData.value = buildTree(allList.value)
    return
  }
  const hit = new Set<string>()
  allList.value.forEach((m) => {
    const hay = `${m.menuName || ''} ${m.perms || ''} ${m.path || ''}`.toLowerCase()
    if (hay.includes(kw)) {
      hit.add(String(m.id))
      let pid = m.parentId
      while (pid && allList.value.find((x) => String(x.id) === String(pid))) {
        hit.add(String(pid))
        pid = allList.value.find((x) => String(x.id) === String(pid))?.parentId
      }
    }
  })
  const filtered = allList.value.filter((m) => hit.has(String(m.id)))
  treeData.value = buildTree(filtered)
}
const resetFilter = () => { keyword.value = ''; treeData.value = buildTree(allList.value) }

/** 父菜单下拉选项(带层级缩进), 编辑时排除自身及其子孙 */
const parentOptions = computed(() => {
  const exclude = new Set<string>()
  if (dialog.isEdit && form.id != null) {
    exclude.add(String(form.id))
    const collect = (pid: any) => {
      allList.value.filter((m) => String(m.parentId) === String(pid)).forEach((c) => {
        exclude.add(String(c.id)); collect(c.id)
      })
    }
    collect(form.id)
  }
  const opts: { id: string; label: string }[] = []
  const walk = (nodes: any[], depth: number) => {
    nodes.forEach((n) => {
      if (!exclude.has(String(n.id))) {
        opts.push({ id: n.id, label: `${'　'.repeat(depth)}${n.menuName}（${typeText(n.menuType)}）` })
        if (n.children?.length) walk(n.children, depth + 1)
      }
    })
  }
  walk(treeData.value, 0)
  return opts
})

// 新增 / 编辑
const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({
  id: undefined as number | string | undefined,
  parentId: 0 as number | string,
  menuName: '',
  menuType: 'C',
  icon: '',
  path: '',
  component: '',
  perms: '',
  sortNo: 0,
  visible: 0,
  status: 0
})
const form = reactive(emptyForm())
const rules: FormRules = {
  menuName: [{ required: true, message: '请输入菜单名称', trigger: 'blur' }],
  menuType: [{ required: true, message: '请选择类型', trigger: 'change' }]
}

const openCreate = (parent: any) => {
  Object.assign(form, emptyForm())
  if (parent) form.parentId = parent.id
  dialog.isEdit = false
  dialog.visible = true
}
const openEdit = (row: any) => {
  Object.assign(form, emptyForm(), row, { parentId: row.parentId ?? 0 })
  dialog.isEdit = true
  dialog.visible = true
}
const onSave = async () => {
  await formRef.value?.validate()
  if (form.menuType === 'F' && !form.perms) {
    ElMessage.warning('按钮类型必须填写权限标识')
    return
  }
  saving.value = true
  try {
    const payload = { ...form, parentId: form.parentId || 0 }
    if (dialog.isEdit) await menuUpdate(payload)
    else await menuCreate(payload)
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally {
    saving.value = false
  }
}
const onDelete = async (row: any) => {
  if (row.children?.length) {
    ElMessage.warning('该菜单存在子菜单, 请先删除子菜单')
    return
  }
  await ElMessageBox.confirm(`确认删除菜单「${row.menuName}」？`, '删除确认', { type: 'warning' })
  await menuDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

onMounted(loadData)
</script>

<style scoped>
.perm-code {
  background: #f1f5f9;
  color: #0f766e;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 12px;
}
</style>
