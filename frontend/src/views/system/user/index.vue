<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="账号 / 姓名 / 邮箱" clearable style="width:240px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button :icon="Upload" @click="onImportClick">导入旧用户</el-button>
      <el-button type="primary" :icon="Plus" @click="openCreate">新增用户</el-button>
      <input ref="fileInput" type="file" accept=".json,application/json" style="display:none" @change="onImportFile" />
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="id" label="ID" width="170" show-overflow-tooltip />
      <el-table-column prop="username" label="账号" width="120" />
      <el-table-column prop="cnName" label="姓名" width="110" />
      <el-table-column prop="email" label="邮箱" min-width="160" show-overflow-tooltip />
      <el-table-column prop="phone" label="手机" width="130" />
      <el-table-column prop="nodeId" label="节点ID" width="90" />
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '正常' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="lastLoginTime" label="最近登录" width="170" />
      <el-table-column label="操作" width="300" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="success" @click="openNodeAuth(row)">节点授权</el-button>
          <el-button link type="warning" @click="openReset(row)">重置密码</el-button>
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

    <!-- 新增 / 编辑用户 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑用户' : '新增用户'" width="580px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="登录账号" prop="username">
          <el-input v-model="form.username" :disabled="dialog.isEdit" placeholder="唯一登录账号" />
        </el-form-item>
        <el-form-item v-if="!dialog.isEdit" label="初始密码">
          <el-input v-model="form.password" show-password placeholder="留空则使用默认 Cmpp@2026" />
        </el-form-item>
        <el-form-item label="姓名" prop="cnName">
          <el-input v-model="form.cnName" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email" />
        </el-form-item>
        <el-form-item label="手机">
          <el-input v-model="form.phone" />
        </el-form-item>
        <el-form-item label="所属节点">
          <el-select v-model="form.nodeId" placeholder="选择频道节点" style="width:100%">
            <el-option v-for="n in nodes" :key="n.id" :label="`${n.nodeName} (${n.nodeCode})`" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple placeholder="选择角色" style="width:100%">
            <el-option v-for="r in roles" :key="r.id" :label="r.roleName" :value="r.id" />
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

    <!-- 重置密码 -->
    <el-dialog v-model="resetDialog.visible" title="重置密码" width="420px">
      <el-form label-width="92px">
        <el-form-item label="新密码">
          <el-input v-model="resetDialog.password" show-password placeholder="至少 6 位" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resetDialog.visible = false">取消</el-button>
        <el-button type="primary" @click="onReset">确认重置</el-button>
      </template>
    </el-dialog>

    <!-- 节点授权(阶段9b-6b: 用户-节点访问授权, 兼容旧系统显式 nodeId 语义) -->
    <el-drawer v-model="authDrawer.visible" :title="`节点授权 - ${authDrawer.username}`" size="560px">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom:14px"
        title="admin 角色默认拥有全部节点，无需在此授权；普通用户勾选节点保存后严格按授权访问，未勾选任何节点时回退到其所属默认节点。"
      />
      <el-transfer
        v-model="authNodeIds"
        :data="nodeTransferData"
        filterable
        filter-placeholder="搜索节点名称/编码"
        :titles="['全部节点', '已授权节点']"
        style="display:flex"
      />
      <template #footer>
        <el-button @click="authDrawer.visible = false">取消</el-button>
        <el-button type="primary" :loading="authSaving" @click="onSaveNodeAuth">保存授权</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus, Upload } from '@element-plus/icons-vue'
import { userPage, userCreate, userUpdate, userDelete, userResetPassword, userRoleIds, userImportLegacy, roleList, nodeList } from '@/api/system'
import { userNodeList, userNodeAssign } from '@/api/userGroup'

// 用户管理 (licx 2026-12)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })
const roles = ref<any[]>([])
const nodes = ref<any[]>([])

const loadData = async () => {
  loading.value = true
  try {
    const res = await userPage(query)
    list.value = res.data.records
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}
const resetQuery = () => {
  query.keyword = ''
  query.pageNum = 1
  loadData()
}

// 新增 / 编辑
const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({
  id: undefined as number | string | undefined,
  username: '',
  password: '',
  cnName: '',
  email: '',
  phone: '',
  nodeId: undefined as number | string | undefined,
  roleIds: [] as (number | string)[],
  status: 0,
  remark: ''
})
const form = reactive(emptyForm())
const rules: FormRules = {
  username: [{ required: true, message: '请输入登录账号', trigger: 'blur' }],
  cnName: [{ required: true, message: '请输入姓名', trigger: 'blur' }]
}

const openCreate = () => {
  Object.assign(form, emptyForm())
  dialog.isEdit = false
  dialog.visible = true
}
const openEdit = async (row: any) => {
  Object.assign(form, emptyForm(), row, { password: '' })
  const res = await userRoleIds(row.id)
  form.roleIds = res.data || []
  dialog.isEdit = true
  dialog.visible = true
}
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (dialog.isEdit) {
      await userUpdate(form)
    } else {
      await userCreate(form)
    }
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally {
    saving.value = false
  }
}
const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除用户「${row.username}」？删除后不可恢复。`, '删除确认', { type: 'warning' })
  await userDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

// 阶段9b-6b-2c: 导入旧 cmpp_user 导出 JSON(旧16位MD5哈希原样保留, 首次登录成功升级BCrypt)
const fileInput = ref<HTMLInputElement | null>(null)
const onImportClick = () => fileInput.value?.click()
const onImportFile = async (e: Event) => {
  const target = e.target as HTMLInputElement
  const file = target.files?.[0]
  target.value = ''
  if (!file) return
  try {
    const text = await file.text()
    const payload = JSON.parse(text)
    const users = Array.isArray(payload) ? payload : (payload.users || [])
    if (!users.length) {
      ElMessage.warning('文件中未找到 users 数组')
      return
    }
    const res = await userImportLegacy(users)
    const d = res.data || {}
    const errs = (d.errors || []).join('\n')
    await ElMessageBox.alert(
      `新建 ${d.userCreated ?? 0} 条，更新 ${d.userUpdated ?? 0} 条，跳过 ${d.userSkipped ?? 0} 条。` +
      (errs ? `\n\n错误明细：\n${errs}` : ''),
      '旧用户导入完成',
      { type: d.userSkipped ? 'warning' : 'success' }
    )
    loadData()
  } catch (err: any) {
    ElMessage.error('导入失败：' + (err?.message || '文件解析或接口异常'))
  }
}

// 重置密码
const resetDialog = reactive({ visible: false, id: '' as number | string, password: '' })
const openReset = (row: any) => {
  resetDialog.id = row.id
  resetDialog.password = ''
  resetDialog.visible = true
}
const onReset = async () => {
  if (!resetDialog.password || resetDialog.password.length < 6) {
    ElMessage.warning('新密码至少 6 位')
    return
  }
  await userResetPassword(resetDialog.id, resetDialog.password)
  ElMessage.success('密码已重置')
  resetDialog.visible = false
}

// 节点授权(阶段9b-6b)
const authSaving = ref(false)
const authDrawer = reactive({ visible: false, userId: '' as number | string, username: '' })
const authNodeIds = ref<string[]>([])
const nodeTransferData = computed(() =>
  nodes.value.map((n: any) => ({ key: String(n.id), label: `${n.nodeName} (${n.nodeCode || n.id})` }))
)
const openNodeAuth = async (row: any) => {
  authDrawer.userId = row.id
  authDrawer.username = row.username
  authNodeIds.value = []
  authDrawer.visible = true
  const res = await userNodeList(row.id)
  authNodeIds.value = (res.data || []).map((x: any) => String(x.nodeId))
}
const onSaveNodeAuth = async () => {
  authSaving.value = true
  try {
    await userNodeAssign(authDrawer.userId, authNodeIds.value)
    ElMessage.success('节点授权已保存')
    authDrawer.visible = false
  } finally {
    authSaving.value = false
  }
}

onMounted(async () => {
  loadData()
  const [r, n] = await Promise.all([roleList(), nodeList()])
  roles.value = r.data
  nodes.value = n.data
})
</script>
