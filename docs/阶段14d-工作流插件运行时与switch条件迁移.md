# 阶段14d · 工作流插件运行时与 switch/condition 脚本条件迁移（插件状态机、网关分支、试跑审计、反查）

> 阶段：阶段14d（阶段14a 签名鉴权、14b DataProvider/Proxy、14c 实例级运维之后的工作流插件运行时补全）
> 日期：2026-12-21　开发者：licx（李昌雪）
> 基线：`cmpp-new`（Spring Boot 3.3.5 + JDK17 + MyBatis-Plus + Sa-Token 1.39.0 + Flowable 7.0.1 + FreeMarker + Rhino 1.7.15；Vue3 + TS + Element Plus 2.8.4 + bpmn-js）
> 前置：阶段6 工作流语义补全（定义/部署/版本/回滚/绑定、实例 start/page/detail/terminate、待办/会签/转办/委派/事件）、阶段7 脚本引擎重建（`ScriptSandboxExecutor` 沙箱 + `scr_script_def` + 调试/版本）、阶段14c 实例级运维已交付并冒烟通过。
> 红线：**忠实旧系统节点（类租户）隔离与设计时/运行时双态逻辑，优化只在实现层；禁止脱离旧逻辑"完全重做/瞎搞"。** 本阶段在 Flowable 7 + 阶段7 Rhino 沙箱上**重建**旧自研工作流的"脚本条件插件 → 引擎选分支 → 插件状态留痕"主链路，操作语义与旧系统一致；第 1、8 节诚实区分"旧语义保真重建"与"未迁移的旧插件套件"。

---

## 0. 结论摘要

- 旧 CMPP 自研工作流的脚本条件插件有两个核心类：`SwitchConditionScriptPlugin`（取 `dataPool.__condition__` 字符串选分支）与 `ConditionScriptPlugin`（取 `dataPool.flag` 布尔选分支），二者都继承 `AbstractScriptPlugin`，执行后把插件状态写入 `PluginStatus`（`1 运行 / 2 异常 / 3 正常终止 / 4 挂起`），异常时可走 `exceptionids` 异常脚本、邮件/短信/RTX 报警并把流程上下文置为挂起。
- 本阶段在新系统上**重建该主链路**：
  - 新增 `wf_plugin_status` 运行时状态表（**V23**），状态码 `1/2/3/4` 对齐旧 `PluginStatus`，并扩展流程实例/定义/业务键/节点/活动/脚本/返回值/错误/耗时/起止时间；
  - 新增 `WfScriptPluginDelegate`（无状态 Spring Bean，BPMN 服务任务 `flowable:expression="${wfScriptPluginDelegate.run(execution,'脚本编码','CONDITION|SWITCH','结果变量')}"` 调用），复用阶段7 Rhino 沙箱执行脚本，CONDITION 写回布尔变量、SWITCH 写回字符串变量，供后续排他网关 UEL 条件选分支；
  - 插件状态审计用 **REQUIRES_NEW 独立事务**落库，服务任务异常导致主流程事务回滚时，异常状态仍保留（冒烟 S17 实测）；
  - 查询侧保真旧 `PluginStatusMapper.getPluginStatus(instanceId)`（按实例）与 `WorkflowStatusService.queryWorkflowInstanceStatus(nodeId,formId,articleId)`（节点+表单+业务键反查），并补分页管理视图与不绑实例的手动试跑。
- 前端新增"审核工作流 → 插件运行状态"页（`/workflow/plugin-status`）：分页管理 / 按流程实例 / 节点·表单·业务键反查三种模式 + 表格展开行（脚本定义/流程定义/业务键/错误详情）+ 脚本条件试跑对话框（CONDITION/SWITCH + 入参 JSON + 结果/耗时/错误展示），并挂路由与左侧菜单。
- 后端编译通过（`cmpp-admin -am package` BUILD_EXIT=0，jar 10:38），重启后 **V23 成功迁移**、health UP（PID 56114）；**带库冒烟 18/18 allPass=true**（`smoke_stage14d_result.json`），覆盖 CONDITION/SWITCH 网关真实分支、状态机、node_id 落库、试跑成功/异常、按实例/反查/分页、401、引擎内异常中断且审计独立保留；前端 `pnpm build` 成功（47.72s，exit0）；CDP 截图 147/148/149 已逐张人工核验。
- 冒烟与截图演示数据均已物理清理（`wf_plugin_status / scr_script_def / wf_process_ext / ACT_HI_PROCINST / ACT_RE_PROCDEF` 核查全 0 残留）。
- **诚实边界**：本阶段是"Flowable + 沙箱重建"，**不是旧 `SwitchConditionScriptPlugin/ConditionScriptPlugin/AbstractScriptPlugin` 的 Action 1:1 平移**（旧实现依赖 `cmpp_script` 旧执行器与自研 `ProcessContext`）；旧插件配置仅部分映射（脚本编码 + 模式 + 结果变量 + 状态审计），`exceptionids` 异常脚本、`mailTo/rtxTo/smsTo` 报警、ForEach/While/Or/And/Async 套件插件、设计器插件节点配置面板均未迁移（拆阶段14e+，见第 8、10 节）。

---

## 1. 旧系统语义方法级核对（先确认"旧系统到底怎么做"）

旧源码：`cmpp_web/src/main/java/com/ifeng/cmpp/workflow/`。

### 1.1 `plugin/SwitchConditionScriptPlugin.java`（开关条件插件）

方法级研读结论（`execute`）：

1. 从 `processContext.getData().get("dataPool")` 取 `Map` 数据池；
2. 注入内置变量 `__curActivity__`（当前活动名）与 `__curPlugin__`（当前插件名）；
3. 调 `scriptService.run(Integer.parseInt(nodeId), dataPool, 0, ScriptType.getInstance("process"), idsArr)` 执行脚本；
4. **正常**：从 `dataPool` 取 `__condition__`（String），`remove` 后返回给引擎选择分支；
5. **异常**：执行 `exceptionidsArr`（`ScriptType` 为 `process_exception`）异常脚本，调 `modifyExceptionPluginStatus`（状态置 2），并 `processContext.setState(5)` 把流程上下文置为挂起。

### 1.2 `plugin/ConditionScriptPlugin.java`（布尔条件插件）

- 与 Switch 同构，区别仅在正常分支取 `dataPool.get("flag")`（Boolean）返回给引擎；
- 旧代码中 `isExecutionTimeExceeded()` 相关分支逻辑本身存在判断缺陷（超时分支与正常分支耦合不清），**新系统不照搬该缺陷**，统一由阶段7 沙箱超时（默认 5000ms）兜底。

### 1.3 `plugin/AbstractScriptPlugin.java`（脚本插件基类）

- **配置注入字段**：`nodeId / mailTo / rtxTo / smsTo / ids / scriptType / suspendsOnException / exceptionids / pluginDefId / subRoutine`；
- `initPluginStatus`：置 `status=1`（运行中）并写 `PluginStatus`（`activityName`、`pluginName=pluginDefId`、`pluginStartTime`）；
- `modifyExceptionPluginStatus`：置 `status=2`（异常）；`modifyNormalTerminatedPluginStatus`：置 `status=3`（正常终止，补 `pluginEndTime`）；`modifyPendingPluginStatus`：置 `status=4`（挂起）；
- `doExceptionAlarm`：异常时按 `mailTo / smsTo / rtxTo` 发邮件/短信/RTX 报警（**新系统外发通道本阶段未迁移**）；
- `maxExecutionTimes` 默认 5（`workflow.properties` 的 `plugin.max_executuion_time`）。

### 1.4 旧插件状态模型与查询

- `model/PluginStatus.java`：`pluginStatusId / processContext / activityName / pluginName / pluginStartTime / pluginEndTime / status(byte) / pluginDef`；
- `model/PluginStatusInfo.java`：仅 `pluginStartDate / pluginEndDate / status(int) / cfgCode`（列表展示视图）；
- `mapper/PluginStatusMapper.java`：仅 `getPluginStatus(int instanceId)` 与 `deleteByPCIdRange(IndexRange)`；
- `service/WorkflowStatusService.java#queryWorkflowInstanceStatus(nodeId, formId, articleId)`：先按 `CmppProcessContext.nodeid + formId + articleId` 定位流程实例，再按 `PluginStatus.processContext.id` 查该实例的插件状态列表。

### 1.5 核对结论：本阶段性质判定

| 能力 | 旧系统是否存在 | 新系统阶段14d 处理方式 | 性质 |
|---|---|---|---|
| 条件脚本执行（布尔 flag / 字符串 __condition__） | 有（Condition/Switch 插件） | Flowable 服务任务 expression + 阶段7 Rhino 沙箱，写回流程变量供网关选分支 | **语义保真重建** |
| 插件状态 1运行/2异常/3终止/4挂起 | 有（`PluginStatus.status`） | 新表 `wf_plugin_status` 状态码 1/2/3/4 对齐，本阶段落地 1/2/3，4 预留 | 保真重建（4 引擎态待 14e） |
| 按实例查插件状态 | 有（`PluginStatusMapper.getPluginStatus`） | `GET /plugin-status/instance/{instanceId}` | 保真 |
| nodeId+formId+articleId 反查 | 有（`WorkflowStatusService.queryWorkflowInstanceStatus`） | `GET /plugin-status/resolve`（articleId=业务键 → 历史实例；未命中经 wf_process_ext 定位定义） | 保真重建 |
| 插件状态分页管理视图 | 旧 Action 以实例状态查看为主，无独立分页管理页 | `GET /plugin-status/page` + 前端三模式页 | 实现层增强 |
| 脚本手动试跑 | 旧系统在设计器/插件配置内调试，无独立运行时试跑端点 | `POST /plugin-status/test-run`（不绑实例，写审计） | 实现层增强 |
| 异常脚本 `exceptionids`（process_exception） | 有 | **未迁移**，拆 14e | 延后，不伪造 |
| 异常报警 mailTo/rtxTo/smsTo | 有（`doExceptionAlarm`） | **未迁移**（外发通道未建），异常仅落库+日志+前端展示 | 延后，不伪造 |
| ForEach/While/Or/And/Async 套件插件 | 有（独立插件类） | **未迁移**，拆 14e+ | 延后 |
| 设计器插件节点配置面板 | 有（旧插件配置表单） | **未迁移**，当前以 BPMN expression + 脚本编码配置 | 延后 |
| 插件状态独立持久化（异常不随主事务回滚） | 旧系统插件状态独立写库 | REQUIRES_NEW 独立事务（S17 实测） | 实现层对齐旧"状态独立留痕"习惯 |

> 说明：重建不等于瞎搞。本阶段严格复用既有工作流主线（`WfProcessExt` 节点归属、Flowable 服务任务/排他网关、阶段7 沙箱与 `scr_script_def`、前端 `workflow` 菜单族），操作入口放在管理员熟悉的"审核工作流"菜单下，状态标签沿用旧 `1/2/3/4` 语义与 Element Plus 视觉，平滑迁移时老用户"配脚本条件 → 跑流程看分支 → 查插件状态/错误"的操作心智保持一致。

---

## 2. 数据模型（V23 新增 `wf_plugin_status`）

迁移脚本：`cmpp-admin/src/main/resources/db/migration/V23__workflow_plugin_status_stage14d.sql`（已在本地库成功应用至 v23）。

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | bigint PK | 雪花主键（BaseEntity 统一） |
| `process_instance_id` | varchar(64)，索引 | Flowable 流程实例 ID；手动试跑为 NULL |
| `process_def_id` | varchar(64) | 流程定义 ID |
| `business_key` | varchar(128) | 业务键（旧 articleId 语义） |
| `node_id` | bigint，索引 | 所属节点（类租户）雪花 ID，经 `wf_process_ext.node_id` 解析 |
| `activity_id` | varchar(64) | 服务任务活动 ID（如 scriptCond）；试跑为 TEST |
| `plugin_def_id` | varchar(128) | 插件/脚本定义编码（scriptCode） |
| `plugin_code` | varchar(64) | 插件类型：`script-condition` / `script-switch` |
| `script_codes` | varchar(512) | 脚本编码快照（兼容旧多脚本 ids） |
| `status` | tinyint，索引 | **1 运行中 / 2 异常 / 3 正常终止 / 4 挂起**（对齐旧 PluginStatus） |
| `result_value` | varchar(1024) | 脚本返回值（CONDITION 为 true/false，SWITCH 为分支 key） |
| `error_message` | text | 异常信息（截断 2000 字符） |
| `cost_ms` | bigint | 沙箱执行耗时 |
| `plugin_start_time` | datetime，索引 | 开始时间（对齐旧 pluginStartTime） |
| `plugin_end_time` | datetime | 结束时间（对齐旧 pluginEndTime） |
| `create_by/create_time/update_by/update_time/deleted` | — | BaseEntity 统一审计列 |

- 4 个索引：`process_instance_id`、`node_id`、`status`、`plugin_start_time`，支撑按实例/节点/状态/时间查询。
- 与旧表差异：旧 `PluginStatus` 以 `processContext` 外键关联自研流程上下文；新系统直接冗余 `process_instance_id/process_def_id/business_key/node_id`，便于 Flowable 实例与历史归档查询，无需依赖旧 `CmppProcessContext` 表。
- 旧 `PluginStatusMapper.deleteByPCIdRange`（按流程上下文范围删除）本阶段未迁移；新系统演示/冒烟数据按 `plugin_def_id` 物理清理，生产审计保留策略列入后续。

---

## 3. 后端实现（`cmpp-business`）

### 3.1 实体与 Mapper

- `workflow/entity/WfPluginStatus.java`：`@TableName("wf_plugin_status")`，继承 `BaseEntity`，字段与 V23 列一一对应。
- `workflow/mapper/WfPluginStatusMapper.java`：`@Mapper extends BaseMapper<WfPluginStatus>`（`CmppApplication` 的 `@MapperScan` 已覆盖 `workflow.mapper`，无需改启动类）。

### 3.2 服务接口 `WfPluginRuntimeService`（5 个方法）

```java
Map<String,Object> runScriptCondition(DelegateExecution execution, String scriptCode, String mode, String resultVar);
Map<String,Object> testRun(String scriptCode, String mode, Map<String,Object> params);
List<WfPluginStatus> listByInstance(String processInstanceId);
PageResult<WfPluginStatus> page(long pageNum, long pageSize, String processInstanceId, Long nodeId, Integer status, String pluginCode);
List<WfPluginStatus> resolveByNodeFormArticle(Long nodeId, Long formId, String articleId);
```

### 3.3 服务实现 `WfPluginRuntimeServiceImpl`（核心）

**（1）引擎内执行 `runScriptCondition`**

- 归一化模式（非 SWITCH 即 CONDITION），结果变量默认 `flag`（CONDITION）/ `__condition__`（SWITCH）；
- 从 `DelegateExecution` 取实例/定义/当前活动，经 `runtimeService` 查业务键，经 `resolveNodeId(processDefId)` 查 `wf_process_ext.node_id` 解析节点归属；
- 组装 `params`：复制流程变量（对齐旧 `dataPool`），注入 `__curActivity__`、`__curPlugin__`；
- 调 `executeAndRecord(..., throwOnError=true)`；
- 成功后**写回流程变量**：CONDITION 写 `Boolean.parseBoolean(resultValue)`，SWITCH 写字符串，供后续排他网关 UEL 读取。

**（2）手动试跑 `testRun`**

- 不绑实例（`processInstanceId/processDefId/businessKey/nodeId=null`，`activityId=TEST`），`throwOnError=false`：脚本失败不抛异常，返回 `status=2 + errorMessage` 供前端展示，同时写一条审计。

**（3）查询**

- `listByInstance`：按 `process_instance_id` 升序（开始时间、id），保真旧 `getPluginStatus`；
- `page`：支持实例 ID / 节点 ID / 状态 / 插件类型过滤，按开始时间、id 倒序分页；
- `resolveByNodeFormArticle`（两级反查，保真旧 `queryWorkflowInstanceStatus`）：
  1. 给了 `articleId`：先按 `ACT_HI_PROCINST.BUSINESS_KEY_ = articleId` 取最新历史实例；
  2. 未命中且给了 `nodeId/formId`：经 `wf_process_ext`（node_id/form_id）定位最新流程定义，再按 `PROC_DEF_ID_` 取该定义最新实例；
  3. 命中实例后返回其插件状态列表；均未命中返回空列表。

**（4）执行与状态机 `executeAndRecord`（REQUIRES_NEW 独立事务）**

1. **加载脚本** `loadScriptSource`：`inline:` 前缀直接作为源码；否则按 `script_code + status=1` 查 `scr_script_def.content`，缺失/停用抛 `FlowableException`；
2. **状态置 1 运行中**：`insertStatusNewTx`（REQUIRES_NEW 提交），记录开始时间；
3. **沙箱执行**：`sandboxExecutor.execute(wrapForLegacyDataPool(code), params, 5000ms)`，异常兜底为 FAIL；
4. **失败 → 状态置 2 异常**：写错误信息（截断 2000）、耗时、结束时间；`throwOnError=true` 时抛 `FlowableException` 中断服务任务（引擎事务回滚，但状态 2 已独立提交保留）；`throwOnError=false`（试跑）正常返回；
5. **成功 → 解析返回值**：CONDITION 要求非空且可解析为布尔（空返回按异常 status=2 处理），SWITCH 要求非空字符串；
6. **状态置 3 正常终止**：写 `result_value`（截断 1024）、耗时、结束时间。

**（5）旧写法兼容 `wrapForLegacyDataPool`**

- 用 IIFE 包装用户脚本：显式 `return` 优先；脚本未 return 时，末尾尝试读取 `dataPool.__condition__` / `dataPool.flag` 副作用并返回，兼容旧插件"往 dataPool 写结果"的写法（阶段7 沙箱 `toJsObject` 新建 JS 对象、Java Map 不被回写，故在脚本层包装提取）。

**（6）节点解析 `resolveNodeId`**

- 按 `process_def_id` 查 `wf_process_ext` 取 `node_id`，落实"流程按节点部署、插件状态带节点归属"的类租户语义。

### 3.4 BPMN 服务任务委托 `WfScriptPluginDelegate`

- `@Component("wfScriptPluginDelegate")`，无状态 Spring Bean（`@RequiredArgsConstructor` 注入服务），线程安全；
- 入口 `run(DelegateExecution execution, String scriptCode, String mode, String resultVar)` 直接委托服务；
- BPMN 用法（已在冒烟流程实测通过）：

```xml
<serviceTask id="scriptCond" name="脚本条件"
    flowable:expression="${wfScriptPluginDelegate.run(execution,'wf.smoke14d.cond','CONDITION','flag')}"/>
<!-- 后续排他网关: ${flag==true} / ${flag==false} -->
```

```xml
<serviceTask id="scriptSwitch" name="开关脚本"
    flowable:expression="${wfScriptPluginDelegate.run(execution,'wf.smoke14d.switch','SWITCH','__condition__')}"/>
<!-- 后续排他网关: ${__condition__=='vip'} / ${__condition__=='normal'} -->
```

> 说明：`flowable:expression` 经 Flowable Spring 表达式解析器访问 Spring Bean 与内置 `execution` 变量；阶段6 已验证 `delegateExpression` 可用，本阶段 expression 方式经 S02–S09 端到端实测同样可用。

### 3.5 控制器 `WfPluginStatusController`（`/api/v1/workflow/plugin-status`）

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/page` | `workflow:instance:list` | 分页（pageNum/pageSize/processInstanceId/nodeId/status/pluginCode） |
| GET | `/instance/{instanceId}` | `workflow:instance:list` | 按实例查（保真旧 getPluginStatus） |
| GET | `/resolve` | `workflow:instance:list` | nodeId/formId/articleId 反查（旧 queryPluginStatus 形态） |
| POST | `/test-run` | `workflow:instance:list` | 手动试跑 `{scriptCode,mode,params}`，返回 `Result.ok("试跑完成", data)` |

- 四端点统一复用 `workflow:instance:list` 权限（admin 超管绕过 `@SaCheckPermission`），**本阶段未新增菜单/权限种子**；独立插件审计权限码列入后续。
- 引擎内脚本缺失/未返回值/执行异常抛 `org.flowable.common.engine.api.FlowableException`，由全局异常处理转为错误响应，服务任务中断、不静默走错分支。

---

## 4. 前端实现（Vue3 + TS + Element Plus）

### 4.1 API 层 `frontend/src/api/workflowPlugin.ts`

封装 `wfPluginStatusPage / wfPluginStatusByInstance / wfPluginStatusResolve / wfPluginStatusTestRun`，走既有 `@/utils/request`（baseURL `/api/v1`，响应拦截器返回整个 `Result`，页面取 `res.data`）。

### 4.2 插件运行状态页 `frontend/src/views/workflow/plugin-status/index.vue`

- **三模式切换**（`el-radio-group`）：分页管理 / 按流程实例 / 节点·表单·业务键反查，切换时清空列表；
- **分页管理**：流程实例 ID、节点 ID、状态下拉（1运行中/2异常/3正常终止/4挂起）、插件类型筛选 + 查询/重置 + 右上"脚本条件试跑"；
- **按流程实例**：输入 Flowable 实例 ID 查插件状态；
- **反查模式**：节点 ID（如 2133218849516236802）、表单 ID（可选）、业务键/文章 ID，对齐旧 `queryPluginStatus` 入参；
- **表格**：展开行（插件定义/脚本、流程定义 ID、业务键、错误信息红色展示）、状态 `el-tag`（运行中 info / 异常 danger / 正常终止 success / 挂起 warning）、流程实例 ID、节点 ID、活动节点、插件类型、返回值（蓝色加粗）、耗时、开始/结束时间；分页器；
- **试跑对话框**：标题"脚本条件试跑（阶段14d）"，顶部 `el-alert` 说明对齐旧 `ConditionScriptPlugin(flag)` / `SwitchConditionScriptPlugin(__condition__)` 与兼容 `dataPool` 旧写法；脚本编码（支持 `inline:` 前缀）、CONDITION/SWITCH 单选、入参 JSON textarea；结果区展示成功/异常标签、返回值、耗时、控制台 stdout、错误信息；试跑成功后若在分页模式自动刷新列表（新增审计行）。

### 4.3 路由与菜单

- `frontend/src/router/index.ts`：在 `workflow/instance` 后新增 `workflow/plugin-status` 路由（`perms: workflow:instance:list`）；
- `frontend/src/layouts/AdminLayout.vue`："审核工作流"子菜单在"流程实例"后新增"插件运行状态"项（Monitor 图标），与既有工作流菜单族视觉一致。

---

## 5. 带库冒烟（18/18 allPass=true）

脚本：`冒烟截图-20261216/smoke_stage14d_plugin_switch.py`（anaconda python3.11 + requests/pymysql；JDBC 直插 3 个 `scr_script_def`：cond/switch/fail；部署三个 BPMN：`smoke14d_gateway`（CONDITION→排他网关）、`smoke14d_switch`（SWITCH→排他网关）、`smoke14d_fail`（引擎内异常）；部署后绑定主节点使 node_id 落库；`atexit` 自清：terminate + 删 `wf_approval_record/wf_plugin_status/scr_script_def/wf_process_ext` + 逐表删 `ACT_HI_*` + `DELETE /definitions/{pdId}?cascade=true`）。
结果：`冒烟截图-20261216/smoke_stage14d_result.json`（`allPass=true, passed=18, total=18`）。

| 编号 | 用例 | 期望 | 结果 |
|---|---|---|---|
| S00 | 准备 3 个脚本定义 | cond/switch/fail 入库 | PASS |
| S01 | 部署条件/开关/异常三流程 | 3 个 processDefId | PASS |
| S02 | 大额 amount=2000（CONDITION） | 走 u_high（flag=true） | PASS |
| S03 | 小额 amount=100（CONDITION） | 走 u_low（flag=false） | PASS |
| S04 | 大额实例插件状态 | status=3、result=true、plugin_code=script-condition、node_id=主节点、activity=scriptCond | PASS |
| S05 | 小额实例插件状态 | status=3、result=false | PASS |
| S06 | VIP level=VIP（SWITCH） | 走 u_vip（__condition__=vip） | PASS |
| S07 | NORMAL level=NORMAL（SWITCH） | 走 u_normal | PASS |
| S08 | VIP 插件状态 | status=3、result=vip、script-switch、node_id | PASS |
| S09 | NORMAL 插件状态 | result=normal | PASS |
| S10 | 手动试跑条件脚本成功 | code=0、status=3、resultValue=true | PASS |
| S11 | 手动试跑异常脚本 | code=0、status=2、errorMessage 含 SMOKE14D_BOOM | PASS |
| S12 | 按实例查询 | `/instance/{piId}` 返回非空 | PASS |
| S13 | nodeId+articleId 反查 | 命中 high 实例（resolve 两级反查） | PASS |
| S14 | 分页查询 pluginCode=script-condition | total≥2 | PASS |
| S15 | 未登录访问 | HTTP 401 或 code=10001 | PASS |
| S16 | 引擎内脚本失败 | 发起被中断（HTTP≥400 或 code≠0） | PASS |
| S17 | 异常审计独立事务保留 | `wf_plugin_status` 中 fail status=2 记录 ≥2（试跑 + 引擎内） | PASS |

> 说明：S02–S09 证明 CONDITION/SWITCH 服务任务表达式在 Flowable 7 真实解析 Spring Bean 并驱动排他网关分支；S04/S08 证明节点归属与活动节点落库；S11/S17 证明异常状态在试跑与引擎内两条路径均落库，且引擎主事务回滚不影响 REQUIRES_NEW 审计；S13 证明旧 `queryPluginStatus` 反查形态在新系统可用。
> 冒烟开发中曾出现 2 个 FAIL，定位为**冒烟脚本自身 SELECT 列索引断言错位**（实际数据 `status,result,plugin_code,node_id,activity` 顺序与断言不一致），后端行为正确；修正断言后 18/18，未改业务代码。

---

## 6. 浏览器截图（CDP 系统 Chrome 9222，1600×1000@2x，逐张人工核验）

演示数据由 `/tmp/shot14d_data.py prep` 准备（2 个流程 + 3 个在途实例：大额/小额/VIP，另试跑 1 条异常脚本产生 status=2 审计），截图后 `clean` 物理清理（`wf_plugin_status/scr_script_def/ACT_HI_PROCINST` 核查全 0）。

| 截图文件 | 内容核验 |
|---|---|
| `147-阶段14d-插件运行状态列表与异常审计.png` | `/workflow/plugin-status` 分页模式共 4 条：首行异常（红标）展开显示"插件定义 wf.shot14d.fail、错误信息 Error: …SMOKE14D_BOOM (cmpp-script#2)"；下方 3 条正常终止（绿标）返回值 vip/false/true，节点 ID、活动节点 scriptSwitch/scriptCond、插件类型、耗时 10/7/15ms、起止时间齐全；左侧"审核工作流-插件运行状态"菜单高亮 |
| `148-阶段14d-脚本条件试跑SWITCH.png` | 试跑对话框：说明 alert 对齐旧 flag/__condition__；脚本编码 wf.shot14d.switch、SWITCH 单选选中、入参 `{"level":"VIP"}`；结果区绿色"执行成功 返回值：vip 耗时 78ms"，顶部"试跑完成"提示；背景列表可见新增试跑审计行 |
| `149-阶段14d-节点业务键反查插件状态.png` | 切到"节点/表单/业务键反查"模式：节点 ID=2133218849516236802、业务键=SHOT14D-COND-HIGH，反查命中 1 行（正常终止、实例 cb5dcc1c…、scriptCond、script-condition、返回 true、15ms），还原旧 queryPluginStatus 操作形态 |

---

## 7. 复现命令

```bash
# 0) 环境：JDK17（本机默认 JAVA_HOME 是 JDK8 且全局 CLASSPATH 被 tools.jar 污染，必须 unset）
cd /Users/licx/Documents/workplace/cmppcode/cmpp-new
export JAVA_HOME=/usr/local/Cellar/openjdk@17/17.0.19/libexec/openjdk.jdk/Contents/Home
unset CLASSPATH

# 1) 后端构建（改了 cmpp-business，用 -am 连带构建 admin）
sh "/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" \
  -pl cmpp-admin -am package -DskipTests
# 期望 BUILD_EXIT=0，产物 cmpp-admin/target/cmpp-admin.jar

# 2) 重启后端（V23 由 Flyway 自动迁移；数据库/Redis 口令经环境变量注入）
kill -9 $(lsof -ti:8080) 2>/dev/null; sleep 2
export CMPP_DB_URL='jdbc:mysql://127.0.0.1:3306/cmpp_new?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&createDatabaseIfNotExist=true'
export CMPP_DB_USER=root CMPP_DB_PASSWORD='Cmpp@2026'
export CMPP_REDIS_HOST=127.0.0.1 CMPP_REDIS_PORT=6379 CMPP_REDIS_PASSWORD= CMPP_CAPTCHA_ENABLED=false
nohup "$JAVA_HOME/bin/java" -jar cmpp-admin/target/cmpp-admin.jar > /tmp/cmpp-backend-stage14d.log 2>&1 &
# 轮询 http://127.0.0.1:8080/actuator/health 至 {"status":"UP"}；日志可见 V23 applied

# 3) 前端生产构建（plugin-status 页 / api / 路由 / 菜单改动）
cd frontend && pnpm build        # 期望 ✓ built，exit0；开发态也可 pnpm dev 走 5173 HMR

# 4) 带库冒烟（anaconda python3.11，含 requests/pymysql；脚本 atexit 自清）
/Users/licx/anaconda3/bin/python3 \
  "/Users/licx/Documents/workplace/cmppcode/冒烟截图-20261216/smoke_stage14d_plugin_switch.py"
# 期望末尾：==== 18/18 allPass=True ====

# 5) 浏览器截图（系统 Chrome 以 --remote-debugging-port=9222 启动；先 prep 演示数据）
/Users/licx/anaconda3/bin/python3 /tmp/shot14d_data.py prep
node /tmp/shot_stage14d.mjs
/Users/licx/anaconda3/bin/python3 /tmp/shot14d_data.py clean
```

---

## 8. 边界与诚实声明（不夸大完成度）

1. **性质边界（重建而非 1:1）**：脚本插件运行时是在 **Flowable 7 + 阶段7 Rhino 沙箱**上的重建，旧 `SwitchConditionScriptPlugin / ConditionScriptPlugin / AbstractScriptPlugin` 依赖 `cmpp_script` 旧执行器（`scriptService.run`）与自研 `ProcessContext/dataPool`，**不是旧 Action 类的逐行平移**。忠实于旧系统的部分是：CONDITION 取布尔 `flag`、SWITCH 取字符串 `__condition__`、插件状态 1/2/3/4、按实例与 nodeId+formId+articleId 查询、异常独立留痕等**语义与操作习惯**；实现层替换为 Flowable 服务任务/网关与沙箱。
2. **旧插件配置仅部分映射**：当前映射为"脚本编码 + 模式（CONDITION/SWITCH）+ 结果变量 + 状态审计"。旧 `AbstractScriptPlugin` 的 `ids / scriptType / suspendsOnException / exceptionids / mailTo / rtxTo / smsTo / subRoutine` 等配置字段未全量迁移；`exceptionids` 异常脚本（`process_exception`）、邮件/短信/RTX 报警、`subRoutine` 子流程均未实现，拆阶段14e+，本阶段不谎称"旧插件全量可用"。
3. **套件插件未迁移**：旧 `ForEach / While / Or / And / Async` 等流程控制插件，以及 HTTP/File/Redis/XML/Text/Zip/QRCode/PinYin 等 23 个脚本插件执行器尚未在工作流插件节点中重建（阶段12 P1 清单），当前仅 CONDITION/SWITCH 两类条件脚本插件落地。
4. **状态码 4（挂起）预留未实现引擎态**：旧 `status=4` 对应 `suspendsOnException=true` 时插件异常后把流程上下文挂起等待人工处理；本阶段 CONDITION/SWITCH 失败默认 `throwOnError` 抛 `FlowableException` 中断服务任务并落 `status=2`，**尚未实现"异常后挂起流程实例 + 人工恢复"的 Flowable 引擎态**（注意与阶段14c 管理员主动实例挂起区分：前者是插件异常挂起，后者是运维态）。`wf_plugin_status.status=4` 枚举与前端标签已预留，引擎闭环列入 14e。
5. **节点（类租户）数据过滤缺口（与 14c 同一缺口）**：`wf_plugin_status.node_id` 已在引擎内执行时经 `wf_process_ext` 解析并落库（S04/S08 实测），但 4 个查询端点仅复用 `workflow:instance:list` 权限（admin 超管可用），**尚未叠加 `WfProcessExt.nodeId` + `data_scope` 的行级数据过滤**；非 admin 节点用户目前可经接口看到全量插件状态。该缺口与阶段14c 实例运维端点一致，列入后续统一补齐，本阶段不谎称已覆盖。
6. **审计独立事务是有意设计**：插件状态用 REQUIRES_NEW 独立提交，引擎服务任务异常导致主流程事务回滚时，`status=1/2` 审计仍保留（S17 实测），这与旧系统"插件状态独立写库"一致；代价是状态表与 Flowable 引擎表非同一事务，极端情况下可能出现"引擎回滚但审计保留"，属预期的留痕行为而非数据不一致。
7. **旧 ConditionScriptPlugin 缺陷不照搬**：旧 `isExecutionTimeExceeded()` 分支逻辑本身有判断缺陷，新系统不复制；脚本执行超时统一由阶段7 沙箱 5000ms 超时控制（`SCRIPT_TIMEOUT_MS`）。
8. **手动试跑不绑实例**：`test-run` 写 `process_instance_id=null、activity_id=TEST、node_id=null` 的审计，用于脚本调试与异常演示，不参与按实例/反查结果；生产环境若需限制试跑权限或记录操作人，可后续加独立权限码与 `create_by` 展示（当前 BaseEntity 已带 create_by，接口层未强制填充操作人展示）。
9. **权限与菜单种子**：复用 `workflow:instance:list`，未新增独立权限码/菜单 SQL 种子；前端菜单项为 `AdminLayout` 静态路由项，admin 超管可见，非 admin 角色需被授予 `workflow:instance:list` 权限码才能访问页面与接口。
10. **旧状态清理接口未迁移**：旧 `PluginStatusMapper.deleteByPCIdRange` 按流程上下文范围批量删除未实现；新系统演示/冒烟数据由脚本按 `plugin_def_id` 物理清理，生产环境的插件状态归档/保留策略（与在途实例归档一起）列入后续。
11. **无外发报警**：旧 `doExceptionAlarm` 的邮件/短信/RTX 外发本阶段未迁移（依赖阶段9 消息/邮件外发通道与凭证），异常当前仅落库、写后端 warn 日志并在前端展开行红色展示。

---

## 9. 本阶段产物清单

**后端（`cmpp-new/cmpp-business/src/main/java/com/cmpp/business/workflow/`）**

- `entity/WfPluginStatus.java`：插件运行状态实体（V23 表）。
- `mapper/WfPluginStatusMapper.java`：MyBatis-Plus Mapper。
- `service/WfPluginRuntimeService.java`：5 方法服务接口。
- `service/impl/WfPluginRuntimeServiceImpl.java`：状态机、REQUIRES_NEW 审计、沙箱执行、IIFE 兼容、两级反查、节点解析。
- `delegate/WfScriptPluginDelegate.java`：`wfScriptPluginDelegate` 无状态 Bean，BPMN expression 入口。
- `controller/WfPluginStatusController.java`：`/api/v1/workflow/plugin-status` 4 端点。
- `cmpp-admin/src/main/resources/db/migration/V23__workflow_plugin_status_stage14d.sql`：建表 + 4 索引。

**前端（`cmpp-new/frontend/src/`）**

- `api/workflowPlugin.ts`：4 个 API。
- `views/workflow/plugin-status/index.vue`：三模式查询 + 展开行 + 试跑对话框。
- `router/index.ts`：新增 `workflow/plugin-status` 路由。
- `layouts/AdminLayout.vue`：审核工作流子菜单新增"插件运行状态"。

**冒烟与截图（`冒烟截图-20261216/`）**

- `smoke_stage14d_plugin_switch.py`、`smoke_stage14d_result.json`（18/18）。
- `147-阶段14d-插件运行状态列表与异常审计.png`、`148-阶段14d-脚本条件试跑SWITCH.png`、`149-阶段14d-节点业务键反查插件状态.png`。

**构建产物**

- `cmpp-new/cmpp-admin/target/cmpp-admin.jar`（本地预构建，10:38，BUILD_EXIT=0，V23 已迁移）。
- `cmpp-new/frontend/dist/`（`pnpm build` 成功，47.72s，含 14d 页面）。

**文档**

- `cmpp-new/docs/阶段14d-工作流插件运行时与switch条件迁移.md`（本文件）。

---

## 10. 下一步建议（阶段14e 候选，承接阶段12 P0/P1 与本阶段遗留）

1. **插件节点套件与异常闭环**：迁移 `exceptionids` 异常脚本（`process_exception`）+ `suspendsOnException` 插件异常挂起/人工恢复（落地 `status=4` 与 Flowable 实例挂起态联动，区别于 14c 管理员运维挂起）；补 ForEach/While/Or/And/Async 网关与 HTTP/File/Redis/XML/Text/Zip/QRCode/PinYin 等脚本插件执行器。
2. **设计器插件节点配置面板**：在 bpmn-js 设计器中提供脚本选择（阶段7 `scr_script_def`）、CONDITION/SWITCH 模式、结果变量、异常脚本、超时、报警收件人配置，保存为 BPMN extensionElements，替代当前手写 expression。
3. **异常报警外发**：接阶段9 消息/邮件通道，重建旧 `doExceptionAlarm` 的 mailTo/rtxTo/smsTo（RTX 可由企业微信/短信网关替代，需在报告中注明适配关系）。
4. **工作流实例与插件状态的节点级数据权限**：为 14c 实例运维端点与 14d 插件状态查询统一叠加 `WfProcessExt.nodeId` + `data_scope` 行级过滤，对齐旧"节点即类租户、流程按节点部署"强约束。
5. **插件状态与实例详情联动**：在阶段14c 实例详情抽屉"审批流转记录"旁挂该实例的插件执行时间线（`wf_plugin_status`），形成"审批 + 插件"统一运行视图。
6. **在途实例归档/回放与失败作业端到端**：异步服务任务失败 → DeadLetterJob → 14c 重试/回退的端到端冒烟；在途实例快照归档与历史回放；旧 `deleteByPCIdRange` 范围清理与插件状态保留策略。
7. 其余阶段12 P1：资源分块续传、内置巡检 Job + 告警 + 前端 JS 日志、邮件/短信外发、2FA/SSO/短信、运行时资源/模板前台页、统一版本/表备份、动态发布状态机、`data_scope` 全量清洗、nonce/凭证审计切 Redis。
