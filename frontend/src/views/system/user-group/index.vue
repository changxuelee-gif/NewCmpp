<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="组名称 / 组编码" clearable style="width:240px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新增用户组</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="id" label="ID" width="170" show-overflow-tooltip />
      <el-table-column prop="groupCode" label="组编码" width="150" />
      <el-table-column prop="groupName" label="组名称" width="180" />
      <el-table-column prop="remark" label="备注" min-width="200" show-overflow-tooltip />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="340" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="success" @click="openMembers(row)">成员管理</el-button>
          <el-button link type="warning" @click="openAuthDrawer(row)">组权限</el-button>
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

    <!-- 新增 / 编辑用户组 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑用户组' : '新增用户组'" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="组名称" prop="groupName">
          <el-input v-model="form.groupName" placeholder="如 开发人员 / 运营人员" />
        </el-form-item>
        <el-form-item label="组编码">
          <el-input v-model="form.groupCode" placeholder="可选, 如 dev / ops; 唯一" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="启用" inactive-text="停用" />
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

    <!-- 成员管理抽屉(对齐旧 cmpp_user_group 多对多) -->
    <el-drawer v-model="memberDrawer.visible" :title="`成员管理 - ${memberDrawer.groupName}`" size="580px">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom:14px"
        title="勾选用户后保存即全量覆盖该组的成员关系(对齐旧 cmpp_user_group)。用户组为组织/业务分组, 系统权限仍由角色(RBAC)授予。"
      />
      <el-transfer
        v-model="memberDrawer.userIds"
        :data="memberCandidates"
        filterable
        filter-placeholder="搜索账号/姓名"
        :titles="['可选用户', '已选成员']"
        style="display:flex"
      />
      <template #footer>
        <el-button @click="memberDrawer.visible = false">取消</el-button>
        <el-button type="primary" :loading="memberSaving" @click="onSaveMembers">保存成员</el-button>
      </template>
    </el-drawer>

    <!-- 组权限路径规则抽屉(阶段13a, 对齐旧 group_permissions.ftl / cmpp_authority) -->
    <el-drawer v-model="authDrawer.visible" :title="`组权限规则 - ${authDrawer.groupName}`" size="780px">
      <el-alert
        type="warning" :closable="false" show-icon style="margin-bottom:14px"
        title="保真旧 cmpp_authority：类型=授权(1)/排除(0，拒绝优先)；操作位 查看/添加/修改/删除/发布；权限表达式为正则、按全匹配判定；先排除后授权，均未命中默认拒绝（空路径放行）。功能级菜单/接口权限仍由角色 RBAC 控制。"
      />
      <div class="toolbar" style="margin-bottom:10px">
        <el-button type="primary" :icon="Plus" @click="openAuthCreate">新增权限规则</el-button>
        <el-button :icon="Refresh" @click="loadAuthList">刷新</el-button>
        <div class="spacer" />
        <el-button type="info" plain @click="authTester.active = authTester.active.length ? [] : ['tester']">
          权限校验器
        </el-button>
      </div>
      <el-table :data="authList" v-loading="authLoading" border stripe size="small">
        <el-table-column prop="authType" label="类型" width="78" align="center">
          <template #default="{ row }">
            <el-tag :type="row.authType === 0 ? 'danger' : 'success'">{{ row.authType === 0 ? '排除' : '授权' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="permissionString" label="权限项" width="168" show-overflow-tooltip />
        <el-table-column prop="powerpath" label="权限校验正则(powerpath)" min-width="220" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="76" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.source === 'legacy' ? 'info' : 'warning'">
              {{ row.source === 'legacy' ? '迁移' : '手工' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="128" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="openAuthEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onAuthDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-collapse v-model="authTester.active" style="margin-top:14px">
        <el-collapse-item title="权限校验器（复刻旧 SecurityManager，供双跑比对）" name="tester">
          <el-form inline>
            <el-form-item label="请求路径">
              <el-input v-model="authTester.path" placeholder="如 /smoke13/list" style="width:240px" />
            </el-form-item>
            <el-form-item label="操作">
              <el-select v-model="authTester.action" style="width:130px">
                <el-option v-for="a in authActions" :key="a.value" :label="a.label" :value="a.value" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="runEvaluate">校验</el-button>
            </el-form-item>
          </el-form>
          <div v-if="authTester.result" style="margin-top:6px">
            <el-tag :type="authTester.result.allowed ? 'success' : 'danger'" size="large">
              {{ authTester.result.allowed ? '允许' : '拒绝' }}
            </el-tag>
            <span style="margin-left:10px;color:#606266">判定：{{ authTester.result.decision }}</span>
            <el-table v-if="authTester.result.matchedRules && authTester.result.matchedRules.length"
                      :data="authTester.result.matchedRules" size="small" border style="margin-top:10px">
              <el-table-column prop="authType" label="类型" width="70" align="center">
                <template #default="{ row }">{{ row.authType === 0 ? '排除' : '授权' }}</template>
              </el-table-column>
              <el-table-column prop="permissionString" label="权限项" width="150" />
              <el-table-column prop="powerpath" label="命中规则" min-width="200" show-overflow-tooltip />
            </el-table>
          </div>
        </el-collapse-item>
      </el-collapse>
    </el-drawer>

    <!-- 新增 / 编辑组权限规则 -->
    <el-dialog v-model="authForm.visible" :title="authForm.isEdit ? '编辑权限规则' : '新增权限规则'"
               width="580px" append-to-body>
      <el-form ref="authFormRef" :model="authForm.model" :rules="authRules" label-width="110px">
        <el-form-item label="类型" prop="authType">
          <el-radio-group v-model="authForm.model.authType">
            <el-radio :value="1">授权(允许)</el-radio>
            <el-radio :value="0">排除(拒绝优先)</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="权限项" prop="permissionBits">
          <el-checkbox-group v-model="authForm.model.permissionBits">
            <el-checkbox v-for="a in authActions" :key="a.value" :value="a.value">{{ a.label }}</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="权限表达式" prop="powerpath">
          <el-input v-model="authForm.model.powerpath" type="textarea" :rows="2"
                    placeholder="正则表达式，全匹配；如 .*smoke13/delete.*" />
        </el-form-item>
        <el-form-item label="权限中文">
          <el-input :model-value="authPermissionString" disabled placeholder="按勾选自动生成" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="authForm.visible = false">取消</el-button>
        <el-button type="primary" :loading="authSaving" @click="onAuthSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { groupPage, groupCreate, groupUpdate, groupDelete, groupMemberIds, groupAssignMembers } from '@/api/userGroup'
import { userPage } from '@/api/system'
import {
  authorityListByGroup, authorityCreate, authorityUpdate, authorityDelete,
  authorityActions, authorityEvaluate
} from '@/api/groupAuthority'

// 用户组管理 (licx 2026-12 阶段9b-6b, 对齐旧 cmpp_group/cmpp_user_group)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })

const loadData = async () => {
  loading.value = true
  try {
    const res = await groupPage(query)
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
  groupCode: '',
  groupName: '',
  remark: '',
  status: 0
})
const form = reactive(emptyForm())
const rules: FormRules = {
  groupName: [{ required: true, message: '请输入组名称', trigger: 'blur' }]
}
const openCreate = () => {
  Object.assign(form, emptyForm())
  dialog.isEdit = false
  dialog.visible = true
}
const openEdit = (row: any) => {
  Object.assign(form, emptyForm(), row)
  dialog.isEdit = true
  dialog.visible = true
}
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (dialog.isEdit) await groupUpdate(form)
    else await groupCreate(form)
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally {
    saving.value = false
  }
}
const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除用户组「${row.groupName}」？其成员关联将一并清除。`, '删除确认', { type: 'warning' })
  await groupDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

// 成员管理
const memberSaving = ref(false)
const memberDrawer = reactive({ visible: false, groupId: '' as number | string, groupName: '', userIds: [] as string[] })
const memberCandidates = ref<{ key: string; label: string }[]>([])

const openMembers = async (row: any) => {
  memberDrawer.groupId = row.id
  memberDrawer.groupName = row.groupName
  memberDrawer.userIds = []
  memberDrawer.visible = true
  const [memberRes, userRes] = await Promise.all([
    groupMemberIds(row.id),
    userPage({ pageNum: 1, pageSize: 500 })
  ])
  memberDrawer.userIds = (memberRes.data || []).map((x: any) => String(x))
  memberCandidates.value = (userRes.data.records || []).map((u: any) => ({
    key: String(u.id),
    label: `${u.username}${u.cnName ? ' (' + u.cnName + ')' : ''}`
  }))
}
const onSaveMembers = async () => {
  memberSaving.value = true
  try {
    await groupAssignMembers(memberDrawer.groupId, memberDrawer.userIds)
    ElMessage.success('成员已更新')
    memberDrawer.visible = false
  } finally {
    memberSaving.value = false
  }
}

// ==================== 组权限路径规则(阶段13a, 保真旧 cmpp_authority) ====================
const authLoading = ref(false)
const authList = ref<any[]>([])
const authActions = ref<{ value: number; label: string }[]>([])
const authDrawer = reactive({ visible: false, groupId: '' as number | string, groupName: '' })
const authSaving = ref(false)
const authFormRef = ref<FormInstance>()
const authForm = reactive({
  visible: false,
  isEdit: false,
  model: {
    id: undefined as number | string | undefined,
    groupId: '' as number | string,
    authType: 1,
    permissionBits: [1] as number[],
    powerpath: ''
  }
})
const authRules: FormRules = {
  powerpath: [{ required: true, message: '请输入权限校验正则', trigger: 'blur' }]
}
const authTester = reactive({ active: [] as string[], path: '', action: 1, result: null as any })

// 勾选操作位 -> 中文权限串(与后端 permissionToString 一致)
const authPermissionString = computed(() =>
  authActions.value
    .filter((a) => authForm.model.permissionBits.includes(a.value))
    .map((a) => a.label)
    .join(',')
)

const openAuthDrawer = async (row: any) => {
  authDrawer.groupId = row.id
  authDrawer.groupName = row.groupName
  authDrawer.visible = true
  authTester.result = null
  authTester.path = ''
  authTester.action = 1
  authTester.active = []
  if (!authActions.value.length) {
    try {
      const res = await authorityActions()
      authActions.value = res.data || []
    } catch {
      /* 元数据加载失败时仍可手工录入 */
    }
  }
  await loadAuthList()
}

const loadAuthList = async () => {
  authLoading.value = true
  try {
    const res = await authorityListByGroup(authDrawer.groupId)
    authList.value = res.data || []
  } finally {
    authLoading.value = false
  }
}

const bitsToArray = (permission: number) =>
  authActions.value.filter((a) => (permission & a.value) !== 0).map((a) => a.value)

const openAuthCreate = () => {
  authForm.isEdit = false
  authForm.model = { id: undefined, groupId: authDrawer.groupId, authType: 1, permissionBits: [1], powerpath: '' }
  authForm.visible = true
}

const openAuthEdit = (row: any) => {
  authForm.isEdit = true
  authForm.model = {
    id: row.id,
    groupId: row.groupId,
    authType: row.authType,
    permissionBits: bitsToArray(row.permission || 0),
    powerpath: row.powerpath
  }
  authForm.visible = true
}

const onAuthSave = async () => {
  await authFormRef.value?.validate()
  const payload: Record<string, unknown> = {
    id: authForm.model.id,
    groupId: authForm.model.groupId,
    authType: authForm.model.authType,
    permission: authForm.model.permissionBits.reduce((s, b) => s + b, 0),
    powerpath: authForm.model.powerpath
  }
  authSaving.value = true
  try {
    if (authForm.isEdit) await authorityUpdate(payload)
    else await authorityCreate(payload)
    ElMessage.success('权限规则已保存')
    authForm.visible = false
    loadAuthList()
  } finally {
    authSaving.value = false
  }
}

const onAuthDelete = async (row: any) => {
  await ElMessageBox.confirm('确认删除该组权限规则？', '删除确认', { type: 'warning' })
  await authorityDelete(row.id)
  ElMessage.success('已删除')
  loadAuthList()
}

const runEvaluate = async () => {
  const res = await authorityEvaluate({
    groupIds: [authDrawer.groupId],
    path: authTester.path,
    action: authTester.action
  })
  authTester.result = res.data
}

onMounted(loadData)
</script>
