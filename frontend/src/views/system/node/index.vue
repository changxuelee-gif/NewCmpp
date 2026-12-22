<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="节点名称 / 编码 / 旧ID" clearable style="width:240px" @keyup.enter="loadData" />
      <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
      <el-button :icon="Refresh" @click="resetQuery">重置</el-button>
      <div class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新增节点</el-button>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="id" label="新主键" width="170" show-overflow-tooltip />
      <el-table-column prop="oldId" label="旧节点ID" width="96" show-overflow-tooltip>
        <template #default="{ row }">{{ row.oldId ?? '—' }}</template>
      </el-table-column>
      <el-table-column prop="nodeCode" label="节点编码" width="110" />
      <el-table-column prop="nodeName" label="节点名称" min-width="180" show-overflow-tooltip />
      <el-table-column prop="domain" label="对外域名" min-width="150" show-overflow-tooltip />
      <el-table-column prop="env" label="环境" width="84">
        <template #default="{ row }">
          <el-tag :type="row.env === 'prod' ? 'danger' : 'info'">{{ row.env || '—' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="84">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'">{{ row.status === 0 ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="环境配置摘要" min-width="230" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="cfg-summary">{{ summary(row) }}</span>
        </template>
      </el-table-column>
      <!-- 阶段9b-6: 操作列不 fixed=right(窄视口阴影遮挡/表头错位), 整表横向滚动; 新增"门户配置"入口 -->
      <el-table-column label="操作" width="272" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openPortal(row)">门户配置</el-button>
          <el-button link type="success" @click="openEnvDrawer(row)">环境</el-button>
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

    <el-dialog v-model="dialog.visible" :title="dialog.isEdit ? '编辑节点环境' : '新增节点'" width="920px" class="node-dialog" @closed="onDialogClosed">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="104px">
        <el-tabs v-model="activeTab">
          <!-- 基础信息 -->
          <el-tab-pane label="基础信息" name="base">
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item label="节点编码" prop="nodeCode">
                  <el-input v-model="form.nodeCode" :disabled="dialog.isEdit" placeholder="如 19001" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="旧节点ID">
                  <el-input-number v-model="form.oldId" :min="0" controls-position="right" style="width:100%" placeholder="旧 cmpp_node.id" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="节点名称" prop="nodeName">
                  <el-input v-model="form.nodeName" placeholder="如 凤凰FM主生产" />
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

          <!-- 七段环境 JSON -->
          <el-tab-pane v-for="tab in jsonTabs" :key="tab.field" :label="tab.label" :name="tab.field">
            <div class="json-toolbar">
              <span class="json-hint">{{ tab.hint }}</span>
              <div>
                <el-button v-if="tab.field === 'envJson'" size="small" :type="envVisual ? 'primary' : 'default'" plain @click="toggleEnvVisual">
                  {{ envVisual ? '切回 JSON 文本' : '可视化表格' }}
                </el-button>
                <el-button size="small" @click="fillTemplate(tab.field, tab.tpl)">填入模板</el-button>
                <el-button size="small" type="primary" plain @click="formatJson(tab.field)">格式化校验</el-button>
              </div>
            </div>
            <!-- 环境变量可视化表格(阶段10a, 对齐旧 NodeEnv env 段 key/value/desc) -->
            <template v-if="tab.field === 'envJson' && envVisual">
              <el-table :data="dialogEnvRows" border size="small" style="margin-bottom:10px">
                <el-table-column label="Key" width="200">
                  <template #default="{ row }"><el-input v-model="row.key" size="small" placeholder="如 siteRoot" /></template>
                </el-table-column>
                <el-table-column label="Value" min-width="260">
                  <template #default="{ row }"><el-input v-model="row.value" size="small" type="textarea" :rows="1" /></template>
                </el-table-column>
                <el-table-column label="说明" min-width="170">
                  <template #default="{ row }"><el-input v-model="row.desc" size="small" /></template>
                </el-table-column>
                <el-table-column label="操作" width="70" align="center">
                  <template #default="{ $index }"><el-button link type="danger" size="small" @click="dialogEnvRows.splice($index, 1)">删</el-button></template>
                </el-table-column>
              </el-table>
              <el-button size="small" type="primary" plain :icon="Plus" @click="dialogEnvRows.push({ key: '', value: '', desc: '' })">新增环境变量</el-button>
            </template>
            <el-input v-else v-model="form[tab.field]" type="textarea" :rows="10" :placeholder="tab.placeholder" class="json-editor" />
          </el-tab-pane>
        </el-tabs>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 阶段9b-6 节点运行时门户配置(设计时): 对齐旧 develop 中按 nodeId 保存 runtimeConfig/sysMenu -->
    <el-drawer v-model="portalDrawer.visible" :title="`节点运行时门户配置 · ${portalDrawer.node?.nodeName || ''}`" size="780px" destroy-on-close>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom:14px"
        :title="`节点 ${portalDrawer.node?.nodeCode || ''}（旧ID ${portalDrawer.node?.oldId ?? '—'}）的运行时门户：菜单 / 欢迎页 / 头尾注入按 nodeId 独立保存，对应旧 cmpp_script(ScriptType.sysMenu / runtimeConfig, bizId=nodeId)。`"
      />
      <el-tabs v-model="portalTab" @tab-change="onPortalTabChange">
        <el-tab-pane label="运行时菜单" name="menu">
          <template v-if="portalMenuIsObject">
            <el-alert type="warning" :closable="false" show-icon style="margin-bottom:10px"
              title="当前菜单为老系统 topBar + accordion 分组结构，可视化表格仅支持扁平数组。请在「菜单 JSON」页签编辑分组/子菜单/外链/iframe 等完整结构，保存后运行时按此递归渲染。" />
            <el-button size="small" type="primary" plain @click="portalTab = 'json'">前往菜单 JSON 编辑</el-button>
          </template>
          <template v-else>
            <div class="portal-menu-toolbar">
              <el-button size="small" type="primary" plain :icon="Plus" @click="addMenuRow">新增菜单项</el-button>
              <span class="json-hint">扁平菜单在运行时门户左侧渲染；path 以 /runtime 开头为门户内页，http(s) 为外链，其余为设计时模块路由。需要分组/子菜单/顶栏按钮请用「菜单 JSON」的 topBar+accordion 结构。</span>
            </div>
            <el-table :data="portalMenus" border size="small">
              <el-table-column label="图标" width="120">
                <template #default="{ row }"><el-input v-model="row.icon" size="small" placeholder="HomeFilled" /></template>
              </el-table-column>
              <el-table-column label="菜单名称" width="150">
                <template #default="{ row }"><el-input v-model="row.title" size="small" placeholder="表单填报" /></template>
              </el-table-column>
              <el-table-column label="标识 key" width="130">
                <template #default="{ row }"><el-input v-model="row.key" size="small" placeholder="form-fill" /></template>
              </el-table-column>
              <el-table-column label="跳转 path" min-width="200">
                <template #default="{ row }"><el-input v-model="row.path" size="small" placeholder="/runtime/form" /></template>
              </el-table-column>
              <el-table-column label="操作" width="128" align="center">
                <template #default="{ $index }">
                  <el-button link size="small" :disabled="$index === 0" @click="moveMenu($index, -1)">上移</el-button>
                  <el-button link size="small" :disabled="$index === portalMenus.length - 1" @click="moveMenu($index, 1)">下移</el-button>
                  <el-button link size="small" type="danger" @click="portalMenus.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
          </template>
        </el-tab-pane>
        <el-tab-pane label="菜单 JSON" name="json">
          <div class="portal-menu-toolbar" style="margin-bottom:8px">
            <el-button size="small" plain @click="insertLegacyMenuTemplate">插入老系统 topBar+accordion 模板</el-button>
            <el-button size="small" plain @click="insertFlatMenuTemplate">插入扁平数组模板</el-button>
            <span class="json-hint">运行时兼容两种结构；topBar 渲染顶栏按钮，accordion 渲染左侧递归菜单，blank=true 新窗口，embed=true 门户内 iframe。</span>
          </div>
          <el-input v-model="portalMenuJson" type="textarea" :rows="16" class="json-editor"
            placeholder='旧扁平数组: [{"key":"home","title":"首页","icon":"HomeFilled","path":"/runtime/home"}]&#10;老系统结构(阶段15 运行时递归渲染): {"topBar":{"children":[{"text":"工具栏","url":"/runtime/home","blank":false}]},"accordion":[{"title":"常用业务","children":[{"text":"表单填报","url":"/runtime/form","blank":false,"tooltip":"节点表单"},{"text":"自定义页面","url":"xlist!render.jhtml?nodeId=16&listId=255","blank":false}]}]}' />
        </el-tab-pane>
        <el-tab-pane label="欢迎页与注入" name="inject">
          <el-form label-width="118px">
            <el-form-item label="欢迎页 URL">
              <el-input v-model="portalForm.welcomeUrl" placeholder="/runtime/home 或 https://... 外链；留空使用默认工作台" />
            </el-form-item>
            <el-form-item label="头部注入 headInject">
              <el-input v-model="portalForm.headInject" type="textarea" :rows="5" placeholder="<style>...</style> 或 <link>，注入运行时 head" />
            </el-form-item>
            <el-form-item label="主体注入 bodyInject">
              <el-input v-model="portalForm.bodyInject" type="textarea" :rows="6" placeholder="<script>...</script> 统计/脚本片段，注入运行时主体" />
            </el-form-item>
            <el-form-item label="状态">
              <el-switch v-model="portalForm.status" :active-value="0" :inactive-value="1" active-text="启用" inactive-text="停用" />
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="portalForm.remark" type="textarea" :rows="2" />
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <!-- 阶段10e: 更新日志对齐旧 runtimeConfig.changelogInject(嵌套 JSON 字符串) -->
        <el-tab-pane label="更新日志" name="changelog">
          <el-alert
            type="info" :closable="false" show-icon style="margin-bottom:10px"
            title="对齐旧 runtimeConfig.changelogInject：JSON 结构 {&quot;changelog&quot;:[{&quot;changeDate&quot;:&quot;2026-12-20&quot;,&quot;changeDetail&quot;:[{&quot;title&quot;:&quot;更新说明&quot;}]}]}；运行时门户工作台展示，留空则不展示。"
          />
          <el-input
            v-model="portalForm.changelogJson" type="textarea" :rows="14" class="json-editor"
            placeholder='{"changelog":[{"changeDate":"2026-12-20","changeDetail":[{"title":"示例更新内容"}]}]}'
          />
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button @click="portalDrawer.visible = false">取消</el-button>
        <el-button type="primary" :loading="portalSaving" @click="savePortal">保存门户配置</el-button>
      </template>
    </el-drawer>

    <!-- 阶段10a 节点物理环境运行时抽屉: 缓存查看/热刷新/环境变量热更新/连接测试 -->
    <el-drawer v-model="envDrawer.visible" :title="`节点环境运行时 · ${envDrawer.node?.nodeName || ''}`" size="860px" destroy-on-close>
      <el-alert
        type="info" :closable="false" show-icon style="margin-bottom:14px"
        :title="`节点 ${envDrawer.node?.nodeCode || ''}（旧ID ${envDrawer.node?.oldId ?? '—'}）：运行时缓存来自 sys_node 七段 JSON；保存环境变量后自动热刷新（对齐旧 NodeEnv.setEnv→refresh）。连接测试为轻量探测（JDBC/HTTP/TCP），深度协议适配在阶段10c/10d。`"
      />
      <div class="env-toolbar">
        <el-button size="small" type="primary" plain :loading="envLoading" @click="loadEnvRuntime">刷新缓存并加载</el-button>
        <el-button size="small" type="success" :loading="envSaving" @click="saveEnvRuntime">保存环境变量(热更新)</el-button>
        <span class="json-hint">共 {{ envRows.length }} 项</span>
      </div>
      <el-table :data="envRows" border size="small" style="margin:10px 0 16px">
        <el-table-column label="Key" width="200">
          <template #default="{ row }"><el-input v-model="row.key" size="small" placeholder="如 siteRoot" /></template>
        </el-table-column>
        <el-table-column label="Value" min-width="260">
          <template #default="{ row }"><el-input v-model="row.value" size="small" type="textarea" :rows="1" /></template>
        </el-table-column>
        <el-table-column label="说明" min-width="160">
          <template #default="{ row }"><el-input v-model="row.desc" size="small" /></template>
        </el-table-column>
        <el-table-column label="操作" width="70" align="center">
          <template #default="{ $index }"><el-button link type="danger" size="small" @click="envRows.splice($index, 1)">删</el-button></template>
        </el-table-column>
      </el-table>
      <el-button size="small" type="primary" plain :icon="Plus" style="margin-bottom:16px" @click="envRows.push({ key: '', value: '', desc: '' })">新增环境变量</el-button>

      <div class="env-test-title">物理连接测试（轻量探测）</div>
      <div class="env-test-grid">
        <el-button v-for="seg in testSegments" :key="seg.key" size="small" :loading="envTesting === seg.key" @click="runTest(seg.key)">
          {{ seg.label }}
        </el-button>
      </div>
      <el-alert
        v-if="envTestResult"
        :type="envTestResult.success ? 'success' : 'error'"
        :closable="false" show-icon style="margin-top:14px"
        :title="`${envTestResult.success ? '连通成功' : '连接失败'} · ${envTestResult.target || ''} · ${envTestResult.elapsedMs}ms`"
        :description="envTestResult.message"
      />

      <!-- 阶段10c 节点动态数据源连接池(默认关闭/显式受控/不替换中心库) -->
      <div class="env-test-title" style="margin-top:18px">节点数据源连接池（master / slave · 阶段10c）</div>
      <el-alert
        :type="dsConfig.enabled ? 'success' : 'warning'"
        :closable="false" show-icon style="margin-bottom:10px"
        :title="dsConfig.enabled ? '动态数据源总开关已开启（仅当前实例内存生效，重启回到配置默认）' : '动态数据源总开关默认关闭：不创建外部节点库连接池、不影响中心库；可临时开启做灰度验证。'"
      />
      <div v-for="seg in ['master','slave']" :key="seg" class="ds-pool-row">
        <div class="ds-pool-head">
          <el-tag size="small" :type="seg === 'master' ? 'danger' : 'success'">{{ seg === 'master' ? '主库 master' : '从库 slave' }}</el-tag>
          <span class="ds-target">{{ dsStatus[seg]?.target || '未配置 ip/port/dbname' }}</span>
          <el-tag size="small" :type="dsStatus[seg]?.poolInitialized ? 'success' : 'info'">
            {{ dsStatus[seg]?.poolInitialized ? '池运行中' : '未初始化' }}
          </el-tag>
          <span v-if="dsStatus[seg]?.metrics" class="ds-metrics">
            活跃 {{ dsStatus[seg].metrics.activeConnections }} / 空闲 {{ dsStatus[seg].metrics.idleConnections }} / 总计 {{ dsStatus[seg].metrics.totalConnections }}
          </span>
          <span class="ds-actions">
            <el-button size="small" type="primary" plain :loading="dsLoading === seg + '-init'" @click="dsInit(seg)">预热建池</el-button>
            <el-button size="small" type="success" plain :loading="dsLoading === seg + '-test'" @click="dsTest(seg)">池化测试</el-button>
            <el-button size="small" type="warning" plain :loading="dsLoading === seg + '-close'" @click="dsClose(seg)">关闭</el-button>
          </span>
        </div>
        <el-alert
          v-if="dsTestResult[seg]"
          :type="dsTestResult[seg].success ? 'success' : 'error'"
          :closable="false" show-icon style="margin-top:6px"
          :title="`${dsTestResult[seg].success ? '池化测试成功' : '池化测试失败'} · ${dsTestResult[seg].elapsedMs}ms`"
          :description="dsTestResult[seg].message"
        />
      </div>
      <div style="margin-top:8px;display:flex;gap:10px">
        <el-button size="small" plain :loading="dsRefreshing" @click="dsRefreshAll">刷新全部池</el-button>
        <el-button size="small" type="primary" plain @click="dsToggleEnabled">
          {{ dsConfig.enabled ? '关闭总开关并回收连接池' : '临时开启总开关(当前实例)' }}
        </el-button>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { nodePage, nodeCreate, nodeUpdate, nodeDelete } from '@/api/system'
import { getNodePortalApi, saveNodePortalApi, type PortalMenu } from '@/api/portal'
import { nodeEnvList, nodeEnvSave, nodeEnvRefresh, nodeEnvTest } from '@/api/nodeEnv'
import { nodeDsConfig, nodeDsStatus, nodeDsInit, nodeDsClose, nodeDsRefresh, nodeDsTest, nodeDsUpdateConfig } from '@/api/nodeDataSource'

// 频道/节点环境管理 (licx 2026-12 阶段4 基础 + 阶段9b-1 增强旧 cmpp_node 七段 JSON + 阶段9b-6 运行时门户配置)
const loading = ref(false)
const list = ref<any[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })

const loadData = async () => {
  loading.value = true
  try {
    const res = await nodePage(query)
    list.value = res.data.records
    total.value = Number(res.data.total)
  } finally {
    loading.value = false
  }
}
const resetQuery = () => { query.keyword = ''; query.pageNum = 1; loadData() }

// 七段 JSON 配置 Tab 定义(对齐旧 cmpp_node: remote/masterdb/slavedb/publicsearch/privatesearch/nosql/env)
const jsonTabs = [
  { field: 'remoteJson', label: '远程主机', hint: '旧 remote: 远程部署/数据路径与 SSH 凭据', placeholder: '{"ip":"","port":22,"uname":"","pwd":"","remoteDeployPath":"","remoteDataPath":""}', tpl: '{"ip":"10.0.0.1","port":22,"uname":"","pwd":"","remoteDeployPath":"/data/cmpp","remoteDataPath":"/data/cmpp/data"}' },
  { field: 'masterDbJson', label: '主库', hint: '旧 masterdb: 主数据库连接', placeholder: '{"ip":"","port":3306,"uname":"","pwd":"","dbname":"","writable":true,"readable":true}', tpl: '{"ip":"127.0.0.1","port":3306,"uname":"root","pwd":"","dbname":"fmdb","writable":true,"readable":true}' },
  { field: 'slaveDbJson', label: '从库', hint: '旧 slavedb: 只读从库连接', placeholder: '{"ip":"","port":3306,"uname":"","pwd":"","dbname":"","writable":false,"readable":true}', tpl: '{"ip":"127.0.0.1","port":3306,"uname":"root","pwd":"","dbname":"fmdb","writable":false,"readable":true}' },
  { field: 'publicSearchJson', label: '公网搜索', hint: '旧 publicsearch: 公网搜索主机数组', placeholder: '[{"ip":"","port":9200}]', tpl: '[{"ip":"127.0.0.1","port":9200}]' },
  { field: 'privateSearchJson', label: '内网搜索', hint: '旧 privatesearch: 内网搜索主机数组', placeholder: '[{"ip":"","port":9200}]', tpl: '[{"ip":"127.0.0.1","port":9200}]' },
  { field: 'nosqlJson', label: 'NoSQL', hint: '旧 nosql: 缓存/NoSQL 主机(旧默认 memcached 11211)', placeholder: '{"ip":"","port":11211}', tpl: '{"ip":"127.0.0.1","port":11211}' },
  { field: 'envJson', label: '环境变量', hint: '旧 env: 节点级键值配置数组(siteRoot/docFieldAdapterCfg 等)', placeholder: '[{"key":"siteRoot","value":"http://...","desc":"当前CMPP系统Url"}]', tpl: '[{"key":"siteRoot","value":"http://fm.cmpp.ifeng.com:8080/","desc":"当前CMPP系统Url"}]' }
]

const formRef = ref<FormInstance>()
const saving = ref(false)
const dialog = reactive({ visible: false, isEdit: false })
const activeTab = ref('base')
const emptyForm = () => ({
  id: undefined as number | string | undefined,
  nodeCode: '', nodeName: '', domain: '', env: 'prod', status: 0, remark: '',
  oldId: null as number | null,
  remoteJson: '', masterDbJson: '', slaveDbJson: '', publicSearchJson: '',
  privateSearchJson: '', nosqlJson: '', envJson: ''
})
const form = reactive(emptyForm())
const rules: FormRules = {
  nodeCode: [{ required: true, message: '请输入节点编码', trigger: 'blur' }],
  nodeName: [{ required: true, message: '请输入节点名称', trigger: 'blur' }]
}

const openCreate = () => { Object.assign(form, emptyForm()); activeTab.value = 'base'; dialog.isEdit = false; dialog.visible = true; envVisual.value = false; dialogEnvRows.value = [] }
const openEdit = (row: any) => {
  Object.assign(form, emptyForm(), row)
  activeTab.value = 'base'; dialog.isEdit = true; dialog.visible = true; envVisual.value = false; dialogEnvRows.value = []
}
const onDialogClosed = () => formRef.value?.resetFields()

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
  // 可视化表格编辑后先同步回 envJson 字符串, 再走既有 JSON 校验与保存
  if (envVisual.value) form.envJson = JSON.stringify(dialogEnvRows.value, null, 2)
  await formRef.value?.validate()
  if (!validateAllJson()) return
  saving.value = true
  try {
    if (dialog.isEdit) await nodeUpdate(form)
    else await nodeCreate(form)
    ElMessage.success('保存成功')
    dialog.visible = false
    loadData()
  } finally { saving.value = false }
}
const onDelete = async (row: any) => {
  await ElMessageBox.confirm(`确认删除节点「${row.nodeName}」？删除后该节点下的接口/消息/资源引用将失去节点归属。`, '删除确认', { type: 'warning' })
  await nodeDelete(row.id)
  ElMessage.success('已删除')
  loadData()
}

// ---------- 阶段9b-6 节点运行时门户配置(设计时) ----------
const portalDrawer = reactive({ visible: false, node: null as any })
const portalTab = ref('menu')
const portalSaving = ref(false)
const portalMenus = ref<PortalMenu[]>([])
const portalMenuJson = ref('[]')
// 阶段15: 菜单 JSON 是否为老系统 topBar+accordion 对象结构(可视化表格仅支持扁平数组)
const portalMenuIsObject = computed(() => {
  try {
    const v = JSON.parse(portalMenuJson.value || '[]')
    return !!v && typeof v === 'object' && !Array.isArray(v)
  } catch {
    return false
  }
})

// 老系统 topBar+accordion 菜单模板(对齐旧 runtime/rtMgr!readSysMenu 返回结构)
const LEGACY_MENU_TEMPLATE = JSON.stringify({
  topBar: {
    children: [
      { text: '运行工作台', url: '/runtime/home', blank: false, tooltip: '节点运行时首页' }
    ]
  },
  accordion: [
    {
      title: '常用业务',
      tooltip: '节点运行时业务菜单',
      children: [
        { text: '表单填报', url: '/runtime/form', blank: false, tooltip: '节点表单填报' },
        { text: '待办审批', url: '/runtime/todo', blank: false },
        { text: '站内消息', url: '/runtime/message', blank: false },
        { text: '发布页面', url: '/runtime/page', blank: false }
      ]
    },
    {
      title: '自定义页面',
      children: [
        { text: '旧 XList 列表', url: '/runtime/xlist?listId=255', blank: false, embed: true, tooltip: '同源自定义页面在门户内 iframe 打开' },
        { text: '外部系统', url: 'https://example.com', blank: true }
      ]
    }
  ]
}, null, 2)
const FLAT_MENU_TEMPLATE = JSON.stringify([
  { key: 'home', title: '运行工作台', icon: 'HomeFilled', path: '/runtime/home' },
  { key: 'form', title: '表单填报', icon: 'Tickets', path: '/runtime/form' },
  { key: 'todo', title: '待办审批', icon: 'Bell', path: '/runtime/todo' }
], null, 2)
function insertLegacyMenuTemplate() {
  portalMenuJson.value = LEGACY_MENU_TEMPLATE
}
function insertFlatMenuTemplate() {
  portalMenuJson.value = FLAT_MENU_TEMPLATE
}
const portalForm = reactive({ welcomeUrl: '', headInject: '', bodyInject: '', changelogJson: '', status: 0, remark: '' })

const openPortal = async (row: any) => {
  portalDrawer.node = row
  portalDrawer.visible = true
  portalTab.value = 'menu'
  portalForm.welcomeUrl = ''
  portalForm.headInject = ''
  portalForm.bodyInject = ''
  portalForm.changelogJson = ''
  portalForm.status = 0
  portalForm.remark = ''
  portalMenus.value = []
  portalMenuJson.value = '[]'
  try {
    const res = await getNodePortalApi(row.id)
    const d = res.data || {}
    portalForm.welcomeUrl = d.welcomeUrl || ''
    portalForm.headInject = d.headInject || ''
    portalForm.bodyInject = d.bodyInject || ''
    portalForm.changelogJson = d.changelogJson || ''
    portalForm.status = d.status ?? 0
    portalForm.remark = d.remark || ''
    // 阶段15: 菜单可能是旧扁平数组或老系统 topBar+accordion 对象; 对象结构仅在 JSON Tab 编辑, 不灌入表格
    let parsed: any = []
    try { parsed = JSON.parse(d.menuJson || '[]') } catch { parsed = [] }
    portalMenus.value = Array.isArray(parsed) ? parsed : []
    portalMenuJson.value = JSON.stringify(parsed, null, 2)
  } catch (e: any) {
    ElMessage.error('门户配置加载失败: ' + (e?.message || ''))
  }
}

const addMenuRow = () => portalMenus.value.push({ key: '', title: '', icon: 'Menu', path: '/runtime/' })
const moveMenu = (i: number, d: number) => {
  const j = i + d
  if (j < 0 || j >= portalMenus.value.length) return
  const a = portalMenus.value
  ;[a[i], a[j]] = [a[j], a[i]]
}

// 可视化表格与 JSON 文本域在切 Tab 时双向同步; 老结构对象不支持表格编辑, JSON 非法时阻止切回可视化
const onPortalTabChange = (name: string | number) => {
  if (name === 'json') {
    // 仅扁平数组可由表格回写; 对象结构保持 JSON 原文, 避免被表格降级覆盖
    if (!portalMenuIsObject.value) {
      portalMenuJson.value = JSON.stringify(portalMenus.value, null, 2)
    }
  } else {
    try {
      const parsed = JSON.parse(portalMenuJson.value || '[]')
      if (Array.isArray(parsed)) {
        portalMenus.value = parsed
      } else {
        // topBar+accordion 对象: 不进入表格, 提示留在 JSON 页签
        ElMessage.info('当前为 topBar+accordion 分组结构，请在「菜单 JSON」页签编辑')
        portalTab.value = 'json'
      }
    } catch (e: any) {
      ElMessage.error('菜单 JSON 非法，无法切回可视化: ' + e.message)
      portalTab.value = 'json'
    }
  }
}

// 收集菜单 JSON 字符串: JSON 页签原样透传(数组或老结构对象); 表格页签序列化为扁平数组
const collectMenuJson = (): string => {
  if (portalTab.value === 'json') {
    const parsed = JSON.parse(portalMenuJson.value || '[]')
    return JSON.stringify(parsed)
  }
  return JSON.stringify(portalMenus.value)
}

const savePortal = async () => {
  let menuJson: string
  try {
    menuJson = collectMenuJson()
  } catch (e: any) {
    ElMessage.error('菜单 JSON 非法: ' + e.message)
    portalTab.value = 'json'
    return
  }
  if (!portalDrawer.node?.id) return
  portalSaving.value = true
  try {
    await saveNodePortalApi({
      nodeId: portalDrawer.node.id,
      nodeCode: portalDrawer.node.nodeCode,
      welcomeUrl: portalForm.welcomeUrl,
      headInject: portalForm.headInject,
      bodyInject: portalForm.bodyInject,
      changelogJson: portalForm.changelogJson,
      menuJson,
      status: portalForm.status,
      remark: portalForm.remark
    })
    ElMessage.success('门户配置已保存（运行时即时生效）')
    portalDrawer.visible = false
  } finally {
    portalSaving.value = false
  }
}

// 列表环境配置摘要
const summary = (row: any) => {
  const parts: string[] = []
  const tryParse = (s: any) => { try { return s ? JSON.parse(s) : null } catch { return null } }
  const remote = tryParse(row.remoteJson); if (remote && remote.ip) parts.push('远程:' + remote.ip)
  const master = tryParse(row.masterDbJson); if (master && master.ip) parts.push('主库:' + master.ip)
  const slave = tryParse(row.slaveDbJson); if (slave && slave.ip) parts.push('从库:' + slave.ip)
  const nosql = tryParse(row.nosqlJson); if (nosql && nosql.ip) parts.push('NoSQL:' + nosql.ip)
  const env = tryParse(row.envJson); if (Array.isArray(env) && env.length) parts.push('环境变量:' + env.length + '项')
  const pub = tryParse(row.publicSearchJson); if (Array.isArray(pub) && pub.length) parts.push('公网搜索:' + pub.length)
  const priv = tryParse(row.privateSearchJson); if (Array.isArray(priv) && priv.length) parts.push('内网搜索:' + priv.length)
  return parts.length ? parts.join(' / ') : '默认空配置(待迁移/补全)'
}

// ---------- 阶段10a 节点物理环境运行时(对齐旧 NodeEnv/EnvPlugin) ----------
const envDrawer = reactive<{ visible: boolean; node: any }>({ visible: false, node: null })
const envRows = ref<Record<string, any>[]>([])          // 运行时抽屉 env 表格
const dialogEnvRows = ref<Record<string, any>[]>([])       // 编辑对话框 envJson 可视化表格
const envVisual = ref(false)
const envLoading = ref(false)
const envSaving = ref(false)
const envTesting = ref('')
const envTestResult = ref<any>(null)
const testSegments = [
  { key: 'master', label: '主库 JDBC' },
  { key: 'slave', label: '从库 JDBC' },
  { key: 'publicSearch', label: '公网搜索 HTTP' },
  { key: 'privateSearch', label: '内网搜索 HTTP' },
  { key: 'nosql', label: 'NoSQL TCP' },
  { key: 'remote', label: '远程主机 TCP' }
]

const openEnvDrawer = async (row: any) => {
  envDrawer.node = row
  envDrawer.visible = true
  envTestResult.value = null
  dsTestResult.value = {}
  envRows.value = []
  await loadEnvRuntime()
  await loadDsConfig()
  await loadDsStatus()
}

// 先触发后端 refresh 热缓存, 再读结构化 env 列表
const loadEnvRuntime = async () => {
  if (!envDrawer.node?.id) return
  envLoading.value = true
  try {
    await nodeEnvRefresh(envDrawer.node.id)
    const res: any = await nodeEnvList(envDrawer.node.id)
    envRows.value = (res.data || []).map((x: any) => ({ ...x }))
  } finally {
    envLoading.value = false
  }
}

// 抽屉内编辑后走 NodeEnvService 批量保存(落库 + 自动 refresh), 与对话框全量更新互补
const saveEnvRuntime = async () => {
  if (!envDrawer.node?.id) return
  envSaving.value = true
  try {
    await nodeEnvSave(envDrawer.node.id, envRows.value)
    ElMessage.success('环境变量已保存并热刷新缓存')
    await loadEnvRuntime()
  } finally {
    envSaving.value = false
  }
}

const runTest = async (seg: string) => {
  if (!envDrawer.node?.id) return
  envTesting.value = seg
  envTestResult.value = null
  try {
    const res: any = await nodeEnvTest(envDrawer.node.id, seg)
    envTestResult.value = res.data
  } finally {
    envTesting.value = ''
  }
}

// ---------- 阶段10c 节点动态数据源连接池(默认关闭/不替换主库) ----------
const dsConfig = ref<any>({ enabled: false })
const dsStatus = ref<any>({})
const dsLoading = ref('')
const dsRefreshing = ref(false)
const dsTestResult = ref<Record<string, any>>({})

const loadDsConfig = async () => {
  try { const res: any = await nodeDsConfig(); dsConfig.value = res.data || {} } catch { /* 忽略 */ }
}
const loadDsStatus = async () => {
  if (!envDrawer.node?.id) return
  try { const res: any = await nodeDsStatus(envDrawer.node.id); dsStatus.value = res.data || {} } catch { /* 忽略 */ }
}
const dsInit = async (seg: string) => {
  if (!envDrawer.node?.id) return
  dsLoading.value = seg + '-init'
  try {
    const res: any = await nodeDsInit(envDrawer.node.id, seg)
    if (res.code === 0) { ElMessage.success('连接池初始化成功'); await loadDsStatus() }
    else { ElMessage.error(res.message || '初始化失败') }
  } finally { dsLoading.value = '' }
}
const dsTest = async (seg: string) => {
  if (!envDrawer.node?.id) return
  dsLoading.value = seg + '-test'
  try {
    const res: any = await nodeDsTest(envDrawer.node.id, seg)
    dsTestResult.value[seg] = res.data
    await loadDsStatus()
  } finally { dsLoading.value = '' }
}
const dsClose = async (seg: string) => {
  if (!envDrawer.node?.id) return
  dsLoading.value = seg + '-close'
  try { await nodeDsClose(envDrawer.node.id, seg); ElMessage.success('连接池已关闭'); await loadDsStatus() }
  finally { dsLoading.value = '' }
}
const dsRefreshAll = async () => {
  if (!envDrawer.node?.id) return
  dsRefreshing.value = true
  try { await nodeDsRefresh(envDrawer.node.id); ElMessage.success('已刷新节点连接池'); await loadDsStatus() }
  finally { dsRefreshing.value = false }
}
const dsToggleEnabled = async () => {
  const next = !dsConfig.value.enabled
  try {
    const res: any = await nodeDsUpdateConfig({ enabled: next })
    if (res.code === 0) {
      dsConfig.value = res.data || dsConfig.value
      ElMessage.success(next ? '已临时开启(仅当前实例)' : '已关闭并回收全部节点连接池')
      await loadDsStatus()
    } else { ElMessage.error(res.message || '操作失败') }
  } catch { /* 忽略 */ }
}

// 编辑对话框: envJson 字符串 <-> 可视化表格双向同步
const toggleEnvVisual = () => {
  if (!envVisual.value) {
    try {
      const arr = JSON.parse(form.envJson || '[]')
      dialogEnvRows.value = Array.isArray(arr) ? arr : []
    } catch (e: any) {
      ElMessage.error('envJson 解析失败: ' + e.message)
      return
    }
    envVisual.value = true
  } else {
    form.envJson = JSON.stringify(dialogEnvRows.value, null, 2)
    envVisual.value = false
  }
}

onMounted(loadData)
</script>

<style scoped>
.cfg-summary { color: #475569; font-size: 12.5px; }
.json-toolbar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
.json-hint { font-size: 12.5px; color: #64748b; }
.json-editor :deep(textarea) { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 12.5px; line-height: 1.6; }
.node-dialog :deep(.el-dialog__body) { max-height: 72vh; overflow-y: auto; }
.portal-menu-toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; }
.env-toolbar { display: flex; align-items: center; gap: 10px; }
.env-test-title { font-weight: 600; font-size: 14px; margin: 4px 0 10px; color: var(--el-text-color-primary); }
.env-test-grid { display: flex; flex-wrap: wrap; gap: 10px; }
.ds-pool-row { border: 1px solid #e2e8f0; border-radius: 10px; padding: 10px 12px; margin-bottom: 10px; background: #f8fafc; }
.ds-pool-head { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.ds-target { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 12.5px; color: #334155; }
.ds-metrics { font-size: 12px; color: #64748b; }
.ds-actions { margin-left: auto; display: flex; gap: 8px; }
</style>
