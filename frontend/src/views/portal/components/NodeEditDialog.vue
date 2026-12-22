<template>
  <!--
    节点配置弹窗(阶段16 对齐旧 cmpp_web index.ftl 的 nodeCreater)
    老系统根页卡片「节点配置 → 修改/查看」与顶部「新建节点」均打开此表单:
      节点名称 + 远程主机 + 主库 + 从库 + 公共检索 + 私有检索 + Nosql + 环境变量
    新系统实现层: 现代 el-dialog + el-tabs, 七段环境以 JSON 文本域编辑(高级可视化/数据源在 /system/node)。
    开发者: licx 2026-12
  -->
  <el-dialog
    :model-value="visible"
    :title="dialogTitle"
    width="920px"
    top="6vh"
    class="node-edit-dialog"
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:visible', v)"
    @closed="onClosed"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="118px" :disabled="readonly">
      <el-tabs v-model="activeTab">
        <!-- 基础信息(对齐老表单 name=name 节点名称 + 新系统编码/域名/环境/状态) -->
        <el-tab-pane label="基础信息" name="base">
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="节点名称" prop="nodeName">
                <el-input v-model="form.nodeName" placeholder="如 凤凰FM主生产" maxlength="40" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="节点编码" prop="nodeCode">
                <el-input v-model="form.nodeCode" :disabled="isEdit" placeholder="如 19001(旧业务节点ID)" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="旧节点ID">
                <el-input-number v-model="form.oldId" :min="0" controls-position="right" style="width:100%" placeholder="旧 cmpp_node.id" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="对外域名">
                <el-input v-model="form.domain" placeholder="如 ifm.ifeng.com" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="环境">
                <el-select v-model="form.env" style="width:100%">
                  <el-option label="生产 prod" value="prod" />
                  <el-option label="测试 test" value="test" />
                  <el-option label="开发 dev" value="dev" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="状态">
                <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="启用" inactive-text="停用" />
              </el-form-item>
            </el-col>
            <el-col :span="24">
              <el-form-item label="备注">
                <el-input v-model="form.remark" type="textarea" :rows="2" />
              </el-form-item>
            </el-col>
          </el-row>
        </el-tab-pane>

        <!-- 七段环境 JSON(字段语义对齐旧 nodeCreater 各 fieldset/jsoneditor) -->
        <el-tab-pane v-for="tab in jsonTabs" :key="tab.field" :label="tab.label" :name="tab.field">
          <div class="json-toolbar">
            <span class="json-hint">{{ tab.hint }}</span>
            <div v-if="!readonly">
              <el-button size="small" @click="fillTemplate(tab.field, tab.tpl)">填入模板</el-button>
              <el-button size="small" type="primary" plain @click="formatJson(tab.field)">格式化校验</el-button>
            </div>
          </div>
          <el-input
            v-model="(form as any)[tab.field]"
            type="textarea"
            :rows="11"
            :placeholder="tab.placeholder"
            class="json-textarea"
          />
        </el-tab-pane>
      </el-tabs>
    </el-form>

    <template #footer>
      <el-button @click="emit('update:visible', false)">{{ readonly ? '关闭' : '取消' }}</el-button>
      <el-button v-if="!readonly" type="primary" :loading="saving" @click="onSave">提交</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { nodeCreate, nodeUpdate } from '@/api/system'

/**
 * 弹窗模式:
 *  - create: 顶部「新建节点」, 空表单, POST /system/nodes
 *  - edit:   卡片「节点配置-修改」, 回显, PUT /system/nodes
 *  - view:   卡片「节点配置-查看」, 只读, 不显示提交
 */
const props = defineProps<{
  visible: boolean
  mode: 'create' | 'edit' | 'view'
  /** edit/view 时传入的节点行(至少含 id); 回显优先用 row 全量字段 */
  node?: Record<string, any> | null
}>()
const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'saved'): void
}>()

const formRef = ref<FormInstance>()
const saving = ref(false)
const activeTab = ref('base')

const isEdit = computed(() => props.mode !== 'create')
const readonly = computed(() => props.mode === 'view')
const dialogTitle = computed(() => {
  if (props.mode === 'create') return '创建新节点'
  if (props.mode === 'view') return `查看节点【${props.node?.nodeName || ''}】的配置信息`
  return `修改节点【${props.node?.nodeName || ''}】的配置信息`
})

// 七段环境配置(对齐旧 index.ftl nodeCreater: 远程/主库/从库/公网检索/私网检索/Nosql/环境变量)
const jsonTabs = [
  { field: 'remoteJson', label: '节点服务器部署', hint: '旧 remoteHostJson: IP/端口/远程部署目录/远程存储目录/用户名/密码', placeholder: '{"ip":"","port":22,"remoteDeployPath":"","remoteDataPath":"","uname":"","pwd":""}', tpl: '{"ip":"10.0.0.1","port":22,"remoteDeployPath":"/data/cmpp","remoteDataPath":"/data/cmpp/data","uname":"","pwd":""}' },
  { field: 'masterDbJson', label: '节点主数据库', hint: '旧 masterDBJson: IP/端口/库名/用户名/密码/是否可读/是否可写', placeholder: '{"ip":"","port":3306,"dbname":"","uname":"","pwd":"","readable":true,"writable":true}', tpl: '{"ip":"127.0.0.1","port":3306,"dbname":"fmdb","uname":"root","pwd":"","readable":true,"writable":true}' },
  { field: 'slaveDbJson', label: '节点从数据库', hint: '旧 slaveDBJson: 只读从库, 默认可读不可写', placeholder: '{"ip":"","port":3306,"dbname":"","uname":"","pwd":"","readable":true,"writable":false}', tpl: '{"ip":"127.0.0.1","port":3306,"dbname":"fmdb","uname":"root","pwd":"","readable":true,"writable":false}' },
  { field: 'publicSearchJson', label: '公共检索服务器', hint: '旧 publicSearchHostsJson: 数组, 每项 ip/port', placeholder: '[{"ip":"","port":9200}]', tpl: '[{"ip":"127.0.0.1","port":9200}]' },
  { field: 'privateSearchJson', label: '私有检索服务器', hint: '旧 privateSearchHostsJson: 数组, 每项 ip/port', placeholder: '[{"ip":"","port":9200}]', tpl: '[{"ip":"127.0.0.1","port":9200}]' },
  { field: 'nosqlJson', label: 'Nosql 服务器', hint: '旧 nosqlHostJson: 旧默认 memcached 端口 11211', placeholder: '{"ip":"","port":11211}', tpl: '{"ip":"127.0.0.1","port":11211}' },
  { field: 'envJson', label: '环境变量', hint: '旧 envMapJson: 数组, 每项 key/value/desc', placeholder: '[{"key":"siteRoot","value":"","desc":"当前CMPP系统Url"}]', tpl: '[{"key":"siteRoot","value":"http://fm.cmpp.ifeng.com:8080/","desc":"当前CMPP系统Url"}]' }
]

const emptyForm = () => ({
  id: undefined as number | string | undefined,
  nodeCode: '', nodeName: '', domain: '', env: 'prod', status: 0, remark: '',
  oldId: null as number | null,
  remoteJson: '', masterDbJson: '', slaveDbJson: '', publicSearchJson: '',
  privateSearchJson: '', nosqlJson: '', envJson: '', developWelcomeUrl: ''
})
const form = reactive(emptyForm())

const rules: FormRules = {
  nodeName: [{ required: true, message: '请输入节点名称', trigger: 'blur' }],
  nodeCode: [{ required: true, message: '请输入节点编码', trigger: 'blur' }]
}

// 弹窗打开时按模式初始化表单
watch(() => props.visible, (v) => {
  if (!v) return
  activeTab.value = 'base'
  Object.assign(form, emptyForm())
  if (props.mode !== 'create' && props.node) {
    // 列表行可能不含七段 JSON(节点上下文 options 是简要信息); 这里由父组件传入详情, 缺省字段留空待补
    Object.assign(form, {
      id: props.node.id,
      nodeCode: props.node.nodeCode || '',
      nodeName: props.node.nodeName || '',
      domain: props.node.domain || '',
      env: props.node.env || 'prod',
      status: props.node.status ?? 0,
      remark: props.node.remark || '',
      oldId: props.node.oldId ?? null,
      remoteJson: props.node.remoteJson || '',
      masterDbJson: props.node.masterDbJson || '',
      slaveDbJson: props.node.slaveDbJson || '',
      publicSearchJson: props.node.publicSearchJson || '',
      privateSearchJson: props.node.privateSearchJson || '',
      nosqlJson: props.node.nosqlJson || '',
      envJson: props.node.envJson || '',
      developWelcomeUrl: props.node.developWelcomeUrl || ''
    })
  }
})

const fillTemplate = (field: string, tpl: string) => { (form as any)[field] = tpl }
const formatJson = (field: string) => {
  const raw = (form as any)[field]
  if (!raw || !raw.trim()) return
  try {
    ;(form as any)[field] = JSON.stringify(JSON.parse(raw), null, 2)
    ElMessage.success('JSON 格式正确')
  } catch (e: any) {
    ElMessage.error('JSON 解析失败: ' + e.message)
  }
}

const validateAllJson = (): boolean => {
  for (const t of jsonTabs) {
    const raw = (form as any)[t.field]
    if (raw && raw.trim()) {
      try { JSON.parse(raw) } catch (e: any) {
        activeTab.value = t.field
        ElMessage.error(`「${t.label}」JSON 非法: ${e.message}`)
        return false
      }
    }
  }
  return true
}

const onSave = async () => {
  await formRef.value?.validate()
  if (!validateAllJson()) return
  saving.value = true
  try {
    if (isEdit.value) {
      await nodeUpdate({ ...form })
      ElMessage.success('节点信息更新成功')
    } else {
      await nodeCreate({ ...form })
      ElMessage.success('提交成功，节点已创建并初始化运行时门户默认配置')
    }
    emit('update:visible', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}

const onClosed = () => formRef.value?.resetFields()
</script>

<style scoped>
.json-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}
.json-hint {
  font-size: 12px;
  color: #64748b;
  line-height: 1.5;
}
.json-textarea :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12.5px;
}
</style>
