<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="角色名称 / 编码" clearable style="width:240px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新增角色</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="id" label="ID" width="170" show-overflow-tooltip />
      <el-table-column prop="roleCode" label="角色编码" width="160" />
      <el-table-column prop="roleName" label="角色名称" width="160" />
      <el-table-column label="数据范围" width="110">
        <template #default="{ row }">
          <el-tag>{{ scopeText(row.dataScope) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '正常' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
      <el-table-column label="操作" width="250" align="center">
        <template #default="{ row }">
          <el-button link type="success" @click="openAuth(row)">菜单授权</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination
        v-model:current-page="query.pageNum"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next, jumper"
        @size-change="loadData"
        @current-change="loadData"
      />
    </div>

    <!-- 新增 / 编辑角色 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑角色' : '新增角色'" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="角色编码" prop="roleCode">
          <el-input v-model="form.roleCode" :disabled="dialog.isEdit" placeholder="如 editor" />
        </el-form-item>
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" />
        </el-form-item>
        <el-form-item label="数据范围">
          <el-select v-model="form.dataScope" style="width:100%">
            <el-option label="全部数据" :value="1" />
            <el-option label="本节点" :value="2" />
            <el-option label="仅本人" :value="3" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="正常" inactive-text="停用" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 菜单授权 -->
    <el-dialog v-model="authDialog.visible" :title="`菜单授权 - ${authDialog.roleName}`" width="560px" @opened="onAuthOpened">
      <div class="auth-toolbar">
        <el-checkbox v-model="authExpandAll" @change="toggleExpand">展开/折叠</el-checkbox>
        <el-checkbox v-model="authCheckAll" @change="toggleCheckAll">全选/全不选</el-checkbox>
        <span class="auth-tip">勾选目录/菜单/按钮, 保存后该角色用户立即生效</span>
      </div>
      <el-tree
        ref="authTreeRef"
        :data="menuTree"
        :props="{ label: 'menuName', children: 'children' }"
        node-key="id"
        show-checkbox
        default-expand-all
        class="auth-tree"
      >
        <template #default="{ data }">
          <span class="tree-node">
            <span>{{ data.menuName }}</span>
            <el-tag size="small" :type="typeTag(data.menuType)" effect="plain" style="margin-left:8px">
              {{ typeText(data.menuType) }}
            </el-tag>
            <code v-if="data.perms" class="perm-code">{{ data.perms }}</code>
          </span>
        </template>
      </el-tree>
      <template #footer>
        <el-button @click="authDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="authSaving" @click="onAuthSave">保存授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { rolePage, roleCreate, roleUpdate, roleDelete, roleMenuIds, roleAssignMenus, menuList } from '@/api/system'

// 角色管理 + 菜单授权 (licx 2026-12 阶段4)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })

const scopeText = (s: number) => ({ 1: '全部数据', 2: '本节点', 3: '仅本人' } as Record<number, string>)[s] || '-'
const typeText = (t: string) => ({ M: '目录', C: '菜单', F: '按钮' } as Record<string, string>)[t] || t
const typeTag = (t: string) => ({ M: 'warning', C: 'primary', F: 'info' } as Record<string, string>)[t] || ''

const loadData = async () => {
  loading.value = true
  try {
    const res = await rolePage(query)
    list.value = res.data.records
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}
const resetQuery = () => { query.keyword = ''; query.pageNum = 1; loadData() }

// ---------- 新增 / 编辑 ----------
const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({ id: undefined as number | string | undefined, roleCode: '', roleName: '', dataScope: 1, status: 0, remark: '' })
const form = reactive(emptyForm())
const rules: FormRules = {
  roleCode: [{ required: true, message: '请输入角色编码', trigger: 'blur' }],
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }]
}
const openCreate = () => { Object.assign(form, emptyForm()); dialog.isEdit = false; dialog.visible = true }
const openEdit = (row: any) => { Object.assign(form, emptyForm(), row); dialog.isEdit = true; dialog.visible = true }
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (dialog.isEdit) await roleUpdate(form)
    else await roleCreate(form)
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally { saving.value = false }
}
const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除角色「${row.roleName}」？`, '删除确认', { type: 'warning' })
  await roleDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

// ---------- 菜单授权 ----------
const authTreeRef = ref<any>()
const menuTree = ref<any[]>([])
const authSaving = ref(false)
const authExpandAll = ref(true)
const authCheckAll = ref(false)
const authDialog = reactive({ visible: false, roleId: '' as number | string, roleName: '' })

/** 平铺菜单 -> 树 */
const buildMenuTree = (list: any[]) => {
  const map = new Map<string, any>()
  const roots: any[] = []
  list.forEach((m) => map.set(String(m.id), { ...m, children: [] }))
  map.forEach((node) => {
    // 雪花 ID 为 19 位字符串, 严禁 Number() 转换(超出 JS 安全整数丢精度), 全程字符串比较
    const pid = node.parentId == null ? '0' : String(node.parentId)
    if (pid && pid !== '0' && map.has(pid)) map.get(pid).children.push(node)
    else roots.push(node)
  })
  const sortRec = (nodes: any[]) => {
    nodes.sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
    nodes.forEach((n) => n.children?.length && sortRec(n.children))
  }
  sortRec(roots)
  return roots
}

const loadMenuTree = async () => {
  const res = await menuList()
  menuTree.value = buildMenuTree(res.data || [])
}

const openAuth = async (row: any) => {
  authDialog.roleId = row.id
  authDialog.roleName = row.roleName
  authCheckAll.value = false
  authDialog.visible = true
  await loadMenuTree()
  // 回显已授权菜单(含半选父节点)
  const res = await roleMenuIds(row.id)
  const ids = (res.data || []).map((x: any) => String(x))
  await nextTick()
  authTreeRef.value?.setCheckedKeys(ids)
}

// 弹窗打开后确保树渲染完成再回显(openAuth 已 await, 此处兜底)
const onAuthOpened = async () => {
  await nextTick()
}

const toggleExpand = (expand: boolean) => {
  const walk = (nodes: any[]) => nodes.forEach((n) => {
    const node = authTreeRef.value?.getNode(n.id)
    if (node) node.expanded = expand
    if (n.children?.length) walk(n.children)
  })
  walk(menuTree.value)
}
const collectAllIds = (nodes: any[]): (number | string)[] =>
  nodes.flatMap((n) => [n.id, ...(n.children?.length ? collectAllIds(n.children) : [])])
const toggleCheckAll = (check: boolean) => {
  if (check) authTreeRef.value?.setCheckedKeys(collectAllIds(menuTree.value))
  else authTreeRef.value?.setCheckedKeys([])
}

const onAuthSave = async () => {
  // 完全勾选 + 半选父节点一并提交, 保证角色菜单完整
  const checked = authTreeRef.value.getCheckedKeys()
  const half = authTreeRef.value.getHalfCheckedKeys()
  const menuIds = [...checked, ...half]
  authSaving.value = true
  try {
    await roleAssignMenus(authDialog.roleId, menuIds)
    ElMessage.success('授权已保存, 该角色用户重新登录后生效')
    authDialog.visible = false
  } finally {
    authSaving.value = false
  }
}

onMounted(loadData)
</script>

<style scoped>
.auth-toolbar {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 12px;
  padding: 8px 12px;
  background: #f8fafc;
  border-radius: 8px;
}
.auth-tip { color: #94a3b8; font-size: 12px; }
.auth-tree {
  max-height: 420px;
  overflow: auto;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 10px 12px;
}
.tree-node { display: inline-flex; align-items: center; }
.perm-code {
  background: #f1f5f9;
  color: #0f766e;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 12px;
  margin-left: 8px;
}
</style>
