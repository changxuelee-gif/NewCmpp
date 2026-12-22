<template>
  <div class="page-card msg-page">
    <!-- 统计卡 -->
    <div class="stat-cards">
      <div class="stat-card">
        <div class="stat-ico" style="background:linear-gradient(135deg,#3b82f6,#2563eb)"><el-icon><Bell /></el-icon></div>
        <div class="stat-body"><div class="stat-num">{{ stats.total }}</div><div class="stat-label">消息总数</div></div>
      </div>
      <div class="stat-card">
        <div class="stat-ico" style="background:linear-gradient(135deg,#22c55e,#16a34a)"><el-icon><CircleCheck /></el-icon></div>
        <div class="stat-body"><div class="stat-num">{{ stats.active }}</div><div class="stat-label">有效公告</div></div>
      </div>
      <div class="stat-card">
        <div class="stat-ico" style="background:linear-gradient(135deg,#f59e0b,#d97706)"><el-icon><CircleClose /></el-icon></div>
        <div class="stat-body"><div class="stat-num">{{ stats.disabled }}</div><div class="stat-label">已停用</div></div>
      </div>
      <div class="stat-card">
        <div class="stat-ico" style="background:linear-gradient(135deg,#8b5cf6,#7c3aed)"><el-icon><Connection /></el-icon></div>
        <div class="stat-body"><div class="stat-num">{{ stats.nodes }}</div><div class="stat-label">关联节点</div></div>
      </div>
    </div>

    <!-- 工具栏 -->
    <div class="toolbar">
      <el-input v-model="query.title" placeholder="消息标题" clearable style="width:220px" @keyup.enter="loadData" />
      <el-select v-model="query.nodeId" placeholder="全部节点" clearable style="width:180px">
        <el-option v-for="n in nodeOptions" :key="n.id" :label="n.nodeName" :value="n.id" />
      </el-select>
      <el-select v-model="query.status" placeholder="状态" clearable style="width:120px">
        <el-option label="有效" :value="0" />
        <el-option label="停用" :value="1" />
      </el-select>
      <el-switch v-model="query.activeOnly" active-text="仅看有效" inline-prompt style="margin-left:4px" />
      <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">发送消息</el-button>
    </div>

    <!-- 表格 -->
    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="id" label="ID" width="170" show-overflow-tooltip />
      <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">
          <el-link type="primary" :underline="false" @click="openDetail(row)">{{ row.title }}</el-link>
        </template>
      </el-table-column>
      <el-table-column label="节点" width="160" show-overflow-tooltip>
        <template #default="{ row }">
          <el-tag v-if="row.nodeId" size="small" type="info">{{ row.nodeName || ('节点#' + row.nodeId) }}</el-tag>
          <el-tag v-else size="small" type="warning">全局</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="creator" label="创建人" width="120" show-overflow-tooltip />
      <el-table-column label="创建时间" width="170">
        <template #default="{ row }">{{ fmt(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="过期时间" width="170">
        <template #default="{ row }">
          <span v-if="!row.expireTime" class="muted">永久有效</span>
          <span v-else :class="{ 'expired': isExpired(row) }">{{ fmt(row.expireTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="118" align="center">
        <template #default="{ row }">
          <div class="status-cell">
            <el-switch :model-value="row.status === 0" @change="(v) => toggleStatus(row, v)" />
            <el-tag size="small" :type="statusMeta(row).type" effect="light">{{ statusMeta(row).text }}</el-tag>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="来源" width="90" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.source === 'legacy' ? 'success' : 'primary'">
            {{ row.source === 'legacy' ? '旧库迁移' : '手工' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170" align="center" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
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

    <!-- 发送/编辑对话框 -->
    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑消息' : '发送消息'" width="660px" @closed="onDialogClosed">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="消息标题" prop="title">
          <el-input v-model="form.title" maxlength="100" show-word-limit placeholder="如: 停机维护通知" />
        </el-form-item>
        <el-form-item label="目标节点">
          <el-select v-model="form.nodeId" clearable placeholder="不选=全局消息(所有节点可见)" style="width:100%">
            <el-option v-for="n in nodeOptions" :key="n.id" :label="n.nodeName + (n.nodeCode ? ' (' + n.nodeCode + ')' : '')" :value="n.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="有效期">
          <el-radio-group v-if="!dialog.isEdit" v-model="form.expireDays">
            <el-radio :value="7">7 天</el-radio>
            <el-radio :value="30">30 天</el-radio>
            <el-radio :value="90">90 天</el-radio>
            <el-radio :value="0">永久</el-radio>
          </el-radio-group>
          <el-date-picker
            v-else
            v-model="form.expireTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="留空=永久有效"
            style="width:100%"
          />
        </el-form-item>
        <el-form-item label="消息内容" prop="content">
          <el-input v-model="form.content" type="textarea" :rows="7" placeholder="支持纯文本公告内容; 旧 cmpp_message.content 原样迁移" />
        </el-form-item>
        <el-form-item v-if="dialog.isEdit" label="状态">
          <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="有效" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detail.visible" title="消息详情" size="520px">
      <div v-if="detail.row" class="detail-box">
        <h3 class="detail-title">{{ detail.row.title }}</h3>
        <div class="detail-meta">
          <el-tag size="small" :type="detail.row.source === 'legacy' ? 'success' : 'primary'">
            {{ detail.row.source === 'legacy' ? '旧库迁移' : '手工' }}
          </el-tag>
          <el-tag size="small" :type="statusMeta(detail.row).type">
            {{ statusMeta(detail.row).text }}
          </el-tag>
          <span>节点: {{ detail.row.nodeName || (detail.row.nodeId ? '#' + detail.row.nodeId : '全局') }}</span>
          <span>创建人: {{ detail.row.creator || '-' }}</span>
          <span>创建: {{ fmt(detail.row.createTime) }}</span>
          <span>过期: {{ detail.row.expireTime ? fmt(detail.row.expireTime) : '永久有效' }}</span>
        </div>
        <el-divider />
        <div class="detail-content">{{ detail.row.content }}</div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus, Bell, CircleCheck, CircleClose, Connection } from '@element-plus/icons-vue'
import { messagePage, messageCreate, messageUpdate, messageDelete } from '@/api/message'
import { nodeList } from '@/api/system'

// 站内消息/公告 (licx 2026-12 阶段9b-1, 对应旧 cmpp_message)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const nodeOptions = ref<any[]>([])
const query = reactive({ pageNum: 1, pageSize: 10, title: '', nodeId: null as number | string | null, status: null as number | null, activeOnly: false })

const stats = reactive({ total: 0, active: 0, disabled: 0, nodes: 0 })

const loadData = async () => {
  loading.value = true
  try {
    const res = await messagePage({
      pageNum: query.pageNum, pageSize: query.pageSize,
      title: query.title || undefined,
      nodeId: query.nodeId || undefined,
      status: query.status === null ? undefined : query.status,
      activeOnly: query.activeOnly || undefined
    })
    list.value = res.data.records
    total.value = Number(res.data.total)
  } finally {
    loading.value = false
  }
}

const loadStats = async () => {
  try {
    const [all, active, disabled, nodes] = await Promise.all([
      messagePage({ pageNum: 1, pageSize: 1 }),
      messagePage({ pageNum: 1, pageSize: 1, activeOnly: true }),
      messagePage({ pageNum: 1, pageSize: 1, status: 1 }),
      nodeList()
    ])
    stats.total = Number(all.data.total)
    stats.active = Number(active.data.total)
    stats.disabled = Number(disabled.data.total)
    stats.nodes = (nodes.data || []).length
    nodeOptions.value = nodes.data || []
  } catch {
    // 统计失败不阻塞列表
  }
}

const onSearch = () => { query.pageNum = 1; loadData() }
const resetQuery = () => {
  query.title = ''; query.nodeId = null; query.status = null; query.activeOnly = false
  query.pageNum = 1; loadData()
}

// 时间兼容格式化(后端可能返回 ISO 字符串或数组)
const fmt = (v: any) => {
  if (!v) return '-'
  if (typeof v === 'string') return v.replace('T', ' ').slice(0, 19)
  if (Array.isArray(v)) {
    const [y, m, d, h = 0, mi = 0, s = 0] = v
    const p = (x: number) => String(x).padStart(2, '0')
    return `${y}-${p(m)}-${p(d)} ${p(h)}:${p(mi)}:${p(s)}`
  }
  return String(v)
}
const isExpired = (row: any) => row.expireTime && new Date(row.expireTime).getTime() < Date.now()
// 三态口径: 人工停用优先; 其次按过期时间判定; 否则有效(永久/未到期)
const statusMeta = (row: any) => {
  if (row.status === 1) return { text: '停用', type: 'danger' as const }
  if (isExpired(row)) return { text: '已过期', type: 'warning' as const }
  return { text: '有效', type: 'success' as const }
}

// ---------- 新增/编辑 ----------
const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const emptyForm = () => ({
  id: undefined as number | string | undefined,
  title: '', content: '', nodeId: null as number | string | null,
  expireDays: 7, expireTime: '' as string, status: 0
})
const form = reactive(emptyForm())
const rules: FormRules = {
  title: [{ required: true, message: '请输入消息标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入消息内容', trigger: 'blur' }]
}

const openCreate = () => { Object.assign(form, emptyForm()); dialog.isEdit = false; dialog.visible = true }
const openEdit = (row: any) => {
  Object.assign(form, emptyForm(), {
    id: row.id, title: row.title, content: row.content, nodeId: row.nodeId,
    expireTime: row.expireTime ? fmt(row.expireTime) : '', status: row.status
  })
  dialog.isEdit = true; dialog.visible = true
}
const onSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (dialog.isEdit) {
      await messageUpdate({
        id: form.id, title: form.title, content: form.content, nodeId: form.nodeId,
        expireTime: form.expireTime || null, status: form.status
      })
    } else {
      await messageCreate({
        title: form.title, content: form.content, nodeId: form.nodeId,
        expireDays: form.expireDays
      })
    }
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData(); loadStats()
  } finally { saving.value = false }
}
const onDialogClosed = () => formRef.value?.resetFields()

const toggleStatus = async (row: any, v: boolean) => {
  await messageUpdate({ id: row.id, status: v ? 0 : 1 })
  ElMessage.success(v ? '已启用' : '已停用')
  loadData(); loadStats()
}

const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除消息「${row.title}」？`, '删除确认', { type: 'warning' })
  await messageDelete(row.id)
  ElMessage.success('已删除')
  loadData(); loadStats()
}

// ---------- 详情 ----------
const detail = reactive({ visible: false, row: null as any })
const openDetail = (row: any) => { detail.row = row; detail.visible = true }

onMounted(() => { loadData(); loadStats() })
</script>

<style scoped>
.msg-page .stat-cards { display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; margin-bottom: 16px; }
.stat-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; background: linear-gradient(135deg, rgba(255,255,255,.92), rgba(244,248,255,.9)); border: 1px solid #e6edf7; border-radius: 14px; box-shadow: 0 6px 18px rgba(37,99,235,.06); }
.stat-ico { width: 46px; height: 46px; border-radius: 12px; display: flex; align-items: center; justify-content: center; color: #fff; font-size: 22px; }
.stat-num { font-size: 24px; font-weight: 700; color: #1e293b; line-height: 1.1; }
.stat-label { font-size: 13px; color: #64748b; margin-top: 2px; }
.muted { color: #94a3b8; }
.expired { color: #ef4444; font-weight: 600; }
.status-cell { display: flex; flex-direction: column; align-items: center; gap: 3px; }
.detail-box { padding: 0 4px; }
.detail-title { margin: 0 0 12px; font-size: 18px; color: #0f172a; }
.detail-meta { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; font-size: 13px; color: #64748b; }
.detail-content { white-space: pre-wrap; line-height: 1.9; color: #334155; font-size: 14px; background: #f8fafc; border: 1px solid #eef2f7; border-radius: 10px; padding: 14px 16px; }
</style>
