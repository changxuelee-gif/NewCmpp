# 阶段14h 流程实例监控分页 SQL 下推 + 运行时门户切换器端到端补测

> 开发者：licx　日期：2026-12-21　工程：`cmpp-new`（Spring Boot 3.3.5 / JDK17 / MyBatis-Plus / Flowable 7.0.1 / Vue3 + Element Plus）
> 阶段定位：在阶段14e（运行时节点隔离）、14f（设计时节点隔离）、14g（切换器会话一致性）基础上，做**实现层性能与分页正确性优化**，并补齐 14g 遗留的运行时门户（PortalLayout）端到端截图验证。**不改变节点（类租户）隔离内核与设计时/运行时双态操作逻辑**。

---

## 0. 结论速览

- **唯一的"全量内存过滤 + 内存分页"工作流列表是 `pageInstances`（流程实例监控）**：阶段14e 之前为 `historyService.list()` 全量拉取 `ACT_HI_PROCINST` → JVM 内 keyword/节点过滤 → `subList` 分页 → 对全部命中实例逐条 `instanceRow`（运行态挂起 + 当前任务 N+1）。
- 阶段14h 将**筛选 / COUNT / 当前页 ID 全部下推 SQL**（新增 `WfInstancePageMapper` + XML），仅当前页实例经 Flowable `processInstanceIds` 取回并复用 `instanceRow` 富化；节点归属口径与旧内存实现**逐分支同构**。
- 顺带修复一个真实分页边界缺陷：**超界页（pageNum 超出总页数）原先返回 `total=0`，现保留正确 total、records 为空**（冒烟 A12 回归）。
- 双模式带库冒烟：**off 17/17、on 26/26 全绿**；CDP 截图 **159/160/161** 逐张视觉核验合格；演示数据与临时授权清理后 **0 残留**。
- 补齐 14g 遗留：**PortalLayout 运行时门户切换器端到端截图（161）**，并更正 14g 报告一处表述——运行时门户切换本就是**无刷新局部更新**（`watch(currentNodeId) → loadConfig()`），整页 reload 仅发生在 AdminLayout 设计时布局。

> 诚实定位：旧实现**功能上 total 与分页其实正确**（先全量过滤再 `subList`），真实缺陷是**全量加载 + 对全部命中实例 N+1 富化**的性能与可扩展性；本阶段是查询实现优化，**不谎称修复了"total 错误"**。

---

## 1. 红线与旧系统语义对齐

1. **节点即租户、设计时/运行时双态**：旧 CMPP 以节点区分业务（类租户），设计时集中在 develop 侧、运行时面向节点业务人员；新系统延续"显式 nodeId 优先 + 用户组授权收口 + 灰度 `cmpp.node.isolation.enabled`（默认关）+ admin 全量"的内核。
2. **优化只在实现层**：本阶段不改接口契约（`GET /workflow/instances/page` 入参 `pageNum/pageSize/keyword/nodeId`、出参 `PageResult{records,total,pageNum,pageSize}` 不变），不改前端，不改节点归属数据模型；仅把内存查询换成等价 SQL 下推。
3. **节点归属唯一来源不变**：实例所属节点仍由 `wf_process_ext.process_def_id → node_id` 解析（与 `WorkflowServiceImpl.resolveNodeIdByPdId` 一致），**不引入流程变量 nodeId 作为列表归属来源**（阶段14e 的 `listRowVisible` 本就只用 ext，本阶段保持）。
4. **灰度默认关、平滑迁移**：`CMPP_NODE_ISOLATION_ENABLED=false` 时，行级 scope 不追加，仅"显式 nodeId 越权拦截"始终生效；off 冒烟 O01–O04 固化该口径。
5. **只读引擎表**：新增 Mapper 仅 `SELECT ACT_HI_PROCINST / ACT_RE_PROCDEF / wf_process_ext`，不写 Flowable 引擎表，不影响引擎写入与版本升级（列名均为 Flowable 7 标准稳定列）。

---

## 2. 审计：工作流各分页查询的下推现状

| 列表 | 实现方式 | 阶段14h 结论 |
|---|---|---|
| 流程定义分页 `pageDefinitions`（设计时） | MyBatis-Plus `selectPage` + `applyDataScope` SQL 下推（14f） | 已下推，**不改** |
| 插件运行状态分页 `WfPluginRuntimeServiceImpl.page` | MyBatis-Plus `selectPage` + `applyDataScope` SQL 下推（14e） | 已下推，**不改** |
| **流程实例分页 `pageInstances`（运行时监控）** | **Flowable `list()` 全量 + 内存过滤 + `subList` + 全量 N+1 富化** | **本阶段下推** |
| 待办 `todoTasks` / 已办 `doneTasks` | `taskAssignee` 天然按人过滤，返回 `List<Map>`（无分页契约），scope=2 用 `taskNodeVisible` 内存谓词 | **本阶段保留**，原因见 §9 边界 |

> 结论：阶段14e/14f 已把"业务表分页"（定义、插件）SQL 化；唯一遗漏的是落在 Flowable 引擎表上的实例监控分页，本阶段补齐。

### 2.1 对 14g 报告的一处更正（PortalLayout 无刷新）

14g 报告第 5 节/边界 5 曾表述"前端切换成功后整页 reload 是既有交互，未做无刷新局部更新"。经阶段14h 精读 `frontend/src/layouts/PortalLayout.vue` 更正：

- **AdminLayout（设计时）**：`onSwitchNode` 成功后 `window.location.reload()`，保证 pinia store/菜单/列表按新会话整体重建（14g 156/158 截图即此布局）。
- **PortalLayout（运行时）**：顶部 `el-select` 绑定 `nodeStore.currentNodeId`，`onSwitchNode` 调 `nodeStore.switchNode(target)` 后 `await loadConfig()`；并通过 `watch(() => nodeStore.currentNodeId, () => loadConfig())` 在节点变化时**局部重载门户配置**（菜单/欢迎页/头尾注入/节点环境），**不整页刷新**（PortalLayout.vue 第 177–193 行）。

161 截图验证：admin 经 POST 切换到 19002 后进入 `/runtime/home`，顶部切换器显示"Redis管理表单(19002)"，欢迎卡与左侧菜单、节点环境 `test · test.cmpp.local` 均按 19002 渲染。

---

## 3. 旧实现真相与缺陷定位（诚实）

阶段14e 的 `pageInstances` 关键逻辑：

```java
List<HistoricProcessInstance> all = historyService.createHistoricProcessInstanceQuery()
        .orderByProcessInstanceStartTime().desc().list();   // 全量拉取
for (HistoricProcessInstance hpi : all) {
    // keyword 内存 contains（businessKey/name/processDefinitionName）
    // 显式 nodeId 内存比较
    // listRowVisible：scope=2 按 ext 节点、scope=3 按 startUserId
    filtered.add(instanceRow(hpi));                        // 对每个命中实例 N+1 富化
}
long total = filtered.size();
List<Map> pageRecords = filtered.subList(from, to);       // 内存分页
```

- **功能正确性**：因为先对全量做完整过滤再 `subList`，`total=filtered.size()` 与当前页数据在功能上是对的，**不存在"total 算错"**。
- **真实缺陷**：
  1. 每次翻页都把 `ACT_HI_PROCINST` 全量载入 JVM（实例量增长后内存/GC/延迟不可控）；
  2. `instanceRow` 对**所有命中实例**（而非仅当前页）执行运行态挂起查询（`runtimeService.createProcessInstanceQuery`）与当前任务查询（`taskService.createTaskQuery`），仅取一页也全量 N+1；
  3. keyword 的"流程定义名"依赖引擎对象，无法在数据库侧组合 OR 过滤。

阶段14h 目标：**筛选/计数/分页下推，富化仅限当前页**，业务口径不变。

---

## 4. 方案设计（实现层优化，不重做）

### 4.1 新增只读分页 Mapper

- `cmpp-business/.../workflow/mapper/WfInstancePageMapper.java`
- `cmpp-business/src/main/resources/mapper/workflow/WfInstancePageMapper.xml`（`application.yml` 已配置 `mapper-locations: classpath*:mapper/**/*.xml`，此前无 XML，本阶段启用）

XML 以同一 `<sql id="instancePageWhere">` 片段供 COUNT 与当前页 ID 查询共用，保证两者 WHERE 完全一致：

```sql
-- 节点归属：相关子查询取该流程定义最早一条未删除扩展的 node_id（对齐 selectOne ... limit 1）
AND (SELECT e.node_id FROM wf_process_ext e
      WHERE e.process_def_id = h.PROC_DEF_ID_ AND e.deleted = 0
      ORDER BY e.id ASC LIMIT 1) = #{nodeFilter}
-- scope=3 发起人
AND h.START_USER_ID_ = #{startUserFilter}
-- keyword OR 三字段（业务键 / 实例名 / 流程定义名）
AND (h.BUSINESS_KEY_ LIKE CONCAT('%',#{keyword},'%')
  OR h.NAME_ LIKE CONCAT('%',#{keyword},'%')
  OR d.NAME_ LIKE CONCAT('%',#{keyword},'%'))
```

- `ACT_HI_PROCINST h` 无流程定义名冗余列，定义名经 `LEFT JOIN ACT_RE_PROCDEF d ON d.ID_ = h.PROC_DEF_ID_` 取 `d.NAME_`（主键一对一，不产生重复行）。
- 节点过滤用**相关子查询等值**而非 JOIN：`nodeFilter` 非空时子查询为 NULL（定义未绑定 ext）的实例自然被排除，与旧内存"显式/scope=2 时 `instNodeId=null` 不命中"一致；`nodeFilter` 为空时不施加节点条件，`LEFT JOIN` 保留未绑定扩展的历史实例（admin/开关关/scope1/scope3）。
- 分页：`ORDER BY h.START_TIME_ DESC, h.ID_ DESC LIMIT #{offset},#{pageSize}`，次级 `ID_` 排序保证同开始时间下分页稳定（旧实现仅按开始时间 desc，本阶段为实现层稳定性增强）。

### 4.2 Service 过滤值解析（与旧内存谓词逐分支同构）

`WorkflowServiceImpl.pageInstances` 重写为：

1. `dataScopeHelper.checkNodeAccessible(nodeId)`（显式越权始终拦截，安全底线不变）；
2. `resolveInstanceNodeFilter(nodeId)` 计算最终节点过滤值；
3. `resolveInstanceStartUserFilter()` 计算 scope=3 发起人过滤值；
4. `countInstancePage(...)` 取 total；`selectInstancePageIds(...)` 取当前页有序 ID；
5. 仅用当前页 ID 调 `historyService...processInstanceIds(new HashSet<>(pageIds)).list()` 取回 `HistoricProcessInstance`，按 SQL 顺序重排后复用既有 `instanceRow(hpi)` 富化（挂起态/当前任务/时间格式化）。

```java
private Long resolveInstanceNodeFilter(Long requestedNodeId) {
    if (requestedNodeId != null) return requestedNodeId;          // 显式优先(含 admin 主动筛选, 开关关也生效)
    if (dataScopeHelper.isIsolationEnabled() && !dataScopeHelper.isAdmin()) {
        Integer scope = dataScopeHelper.currentDataScope();
        if (scope != null && scope == 2) return dataScopeHelper.currentNodeId(); // scope=2 本节点
    }
    return null;                                                   // admin/开关关/scope1/快照缺失
}

private String resolveInstanceStartUserFilter() {
    if (dataScopeHelper.isIsolationEnabled() && !dataScopeHelper.isAdmin()) {
        Integer scope = dataScopeHelper.currentDataScope();
        if (scope != null && scope == 3) return String.valueOf(dataScopeHelper.currentUserId());
    }
    return null;
}
```

### 4.3 同口径映射表（旧内存 → 新 SQL）

| 场景 | 旧内存判定 | 新 SQL 过滤值 | 一致性 |
|---|---|---|---|
| admin 无 nodeId | `listRowVisible` 直接放行 | `nodeFilter=null`，无节点条件 | ✅ |
| admin 显式 nodeId | 503 行无条件 `nodeId.equals(instNodeId)` | `nodeFilter=nodeId`（子查询等值） | ✅ |
| 开关关 + 普通用户无 nodeId | `listRowVisible` 开关关放行 | `nodeFilter=null`、`startUser=null` | ✅ |
| 开关开 + scope=2 + 无 nodeId | `instNodeId == effectiveNodeId(null)=currentNodeId` | `nodeFilter=currentNodeId()` | ✅ |
| 开关开 + scope=2 + 显式 nodeId | 显式条件 + scope 都按该 nodeId | `nodeFilter=requestedNodeId`（显式优先） | ✅ |
| 开关开 + scope=3 | `startUserId == currentUserId`（不判节点，除非显式） | `startUserFilter=currentUserId`；显式 nodeId 时 AND 节点 | ✅ |
| scope=1 / 快照缺失 | 放行 | 两个 filter 均 null | ✅ |
| 显式越权 nodeId（任意模式） | `checkNodeAccessible` 抛 10003 | 入口拦截，不进入 SQL | ✅ |

### 4.4 性能索引（V24）

`wf_process_ext` 原仅有 `idx_wf_ext_node(node_id)`，按 `process_def_id` 反查节点会全表扫描。新增：

```sql
-- V24__wf_ext_defid_index_stage14h.sql
ALTER TABLE wf_process_ext ADD INDEX idx_wf_ext_defid_node (process_def_id, node_id);
```

Flyway 已在启动时应用（`now at version v24`）；纯加索引、不改数据，可回滚 `DROP INDEX`。保留旧 `idx_wf_ext_node` 不删。

### 4.5 修复的真实边界缺陷：超界页 total 保留

冒烟 A12 发现：当 `total>0` 但 `offset` 超出总页数时，`selectInstancePageIds` 返回空，初版代码误用 `PageResult.empty(pageNum,pageSize)`（其 `total=0`），导致前端分页器丢失总页数。修复为：

```java
if (pageIds == null || pageIds.isEmpty()) {
    // 超界页: records 为空但 total 必须原样保留
    return new PageResult<>(new ArrayList<>(), total, pageNum, pageSize);
}
```

A12 现断言：`pageNum=999` 时 `records=[]` 且 `total=12`。

---

## 5. 验证结果

### 5.1 编译与构建

- 后端：`mvn -pl cmpp-admin -am package -DskipTests` → **BUILD_EXIT=0**，`cmpp-admin/target/cmpp-admin.jar` 73,660,354 B（含超界页修复）。
- 前端：本阶段**无前端代码改动**（接口契约不变），`frontend/dist` 沿用阶段14g 已通过 `pnpm build` 的产物。

### 5.2 双模式带库冒烟

脚本：`冒烟截图-20261216/smoke_stage14h_instance_page_pushdown.py`（anaconda python3.11 + requests/pymysql，`SMOKE14H_MODE=off|on`，atexit 自清）。

| 模式 | 结果 | 结果文件 |
|---|---|---|
| off（`CMPP_NODE_ISOLATION_ENABLED=false`） | **17/17 PASS** | `smoke_stage14h_result_off.json` |
| on（`=true`） | **26/26 PASS** | `smoke_stage14h_result_on.json` |

**off 用例（17）**：S00 造数（双节点流程 + 3A+12B）；A01 admin total==库内 `ACT_HI_PROCINST` 计数；A02 首页 5 条；A03 第1/2页 ID 无交集；A04 keyword=SMOKE14H 命中 15；A05 含全部唯一 businessKey；A06 精确 businessKey 仅 1；A07/A08 admin nodeId=19002/19001 total==SQL 同口径计数且含本节点实例；A09 合法但不存在节点 total=0；A10 组合条件 12 条分 3 页 5/5/2 无重复；**A11 第1页接口 ID 顺序与 SQL `ORDER BY` 完全一致**；A12 超界页空 records 且 total=12；O01 demo_ops 开关关无 nodeId 见全量；O02 显式 19001 越权 10003；O03 显式 19002 放行；O04 显式 nodeId=0 拒绝。

**on 用例（26，含通用 A 系列 13 项回归）**：N01 admin 全量；N02 demo_ops scope=2 无 nodeId 仅见 19002 的 12 条 B（无 A）；N02b 无 keyword 无 nodeId total==SQL nodeFilter=19002 计数；N03 显式 19002 放行；N04 显式 19001 越权；N05 nodeId=0 拒绝；N06 未授权 19003 拒绝；N07 scope=2 下 keyword 命中 19001 的 A 被节点 AND 排除 total=0；N08 scope=2 分页 12 条三页无重复；N09 临时授权 19001（固定 id，atexit 删除）并**重新登录刷新会话快照**后：N09a 会话保持归属 19001 仅见 3 条 A、N09b 显式 nodeId=19002 优先于会话当前节点见 12 条 B、N09c 显式 19001 见 3 条、N09d 显式 19003 仍拒绝。

> 冒烟中 Python 端用与 `WfInstancePageMapper.xml` **完全相同的 WHERE/ORDER BY** 直查 MySQL 做对照（`db_count/db_page_ids`），A01/A07/A08/N02b/A11 均为接口与直查强一致断言，而非仅断言 code=0。

### 5.3 浏览器截图（CDP 9222，1600×1000@2x，逐张 Read 核验）

| 编号 | 内容 | 核验要点 |
|---|---|---|
| 159 | `159-阶段14h-admin实例监控SQL下推分页与关键词.png` | admin keyword=SHOT14H 共 8 条（5×19002 + 3×19001），分页器"共 8 条"，状态/当前节点/操作列完整 |
| 160 | `160-阶段14h-demo_ops运行时scope2实例仅19002.png` | demo_ops（运营小张）切换器 19002，仅 5 条 GW2-19002、无 GW1，"共 5 条"，无 loading 遮罩（首版截图因遮罩未退重截） |
| 161 | `161-阶段14h-admin运行时门户PortalLayout切换器联动.png` | `/runtime/home` PortalLayout：切换器"Redis管理表单(19002)"、欢迎卡"当前运行节点 Redis管理表单(19002) test·test.cmpp.local"、6 张运行时功能卡、左侧运行时菜单 |

### 5.4 数据自清

- 冒烟 `atexit` 物理清理流程实例/Flowable 历史与运行时表/`wf_process_ext`/部署/临时授权；off/on 跑完独立 SQL 复核 `SMOKE14H-%` 实例、`smoke14h_%` 扩展、`SMOKE14H-TEMP-AUTH` 授权均为 **0**。
- 截图演示数据由 `/tmp/shot14h_clean.py` 清理，复核 `SHOT14H-%` 实例、`shot14h_*` 扩展、截图临时授权均为 **0**（14h 截图未插临时授权）。
- 库中既有阶段6/员工入职等历史演示流程未改动。

---

## 6. 代码改动清单

| 文件 | 类型 | 说明 |
|---|---|---|
| `cmpp-business/.../workflow/mapper/WfInstancePageMapper.java` | 新增 | 只读分页 Mapper 接口（count + 当前页 ID） |
| `cmpp-business/src/main/resources/mapper/workflow/WfInstancePageMapper.xml` | 新增 | 共用 WHERE 片段、COUNT、分页 ID 查询 |
| `cmpp-admin/src/main/resources/db/migration/V24__wf_ext_defid_index_stage14h.sql` | 新增 | `idx_wf_ext_defid_node(process_def_id,node_id)` |
| `cmpp-business/.../workflow/service/impl/WorkflowServiceImpl.java` | 修改 | 注入 Mapper；重写 `pageInstances`；删除旧内存谓词 `listRowVisible`；新增 `resolveInstanceNodeFilter/resolveInstanceStartUserFilter`；修正 `visibleNodeIds` 注释引用 |
| `冒烟截图-20261216/smoke_stage14h_instance_page_pushdown.py` | 新增 | 双模式冒烟（off 17 / on 26） |
| `冒烟截图-20261216/smoke_stage14h_result_off.json`、`..._on.json` | 新增 | 冒烟结果 |
| `冒烟截图-20261216/159/160/161-*.png` | 新增 | 浏览器截图 |

> 待办/已办仍使用的 `taskNodeVisible` 保留；`DataScopeHelper.effectiveNodeId` 仍被其使用，未删除。

---

## 7. 复现命令

```bash
# 1) 编译（JDK17 + 项目内置 Maven；fresh shell 需先 export JAVA_HOME 并 unset CLASSPATH）
cd /Users/licx/Documents/workplace/cmppcode/cmpp-new
export JAVA_HOME=/usr/local/Cellar/openjdk@17/17.0.19/libexec/openjdk.jdk/Contents/Home
unset CLASSPATH
sh "/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" -pl cmpp-admin -am package -DskipTests

# 2) off 模式启动（默认 CMPP_NODE_ISOLATION_ENABLED=false）
export CMPP_DB_URL='jdbc:mysql://127.0.0.1:3306/cmpp_new?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&createDatabaseIfNotExist=true'
export CMPP_DB_USER=root CMPP_DB_PASSWORD='Cmpp@2026' CMPP_REDIS_HOST=127.0.0.1 CMPP_REDIS_PORT=6379 CMPP_REDIS_PASSWORD= CMPP_CAPTCHA_ENABLED=false
nohup "$JAVA_HOME/bin/java" -jar cmpp-admin/target/cmpp-admin.jar > /tmp/cmpp-backend-stage14h-off.log 2>&1 &
# 轮询 curl http://127.0.0.1:8080/actuator/health 至 UP

# 3) off 冒烟
cd /Users/licx/Documents/workplace/cmppcode/冒烟截图-20261216
SMOKE14H_MODE=off /Users/licx/anaconda3/bin/python3 smoke_stage14h_instance_page_pushdown.py

# 4) on 模式：kill 后以 CMPP_NODE_ISOLATION_ENABLED=true 重启，再跑
SMOKE14H_MODE=on /Users/licx/anaconda3/bin/python3 smoke_stage14h_instance_page_pushdown.py
```

最终交付运行态恢复为 **off 默认**（PID 见交付时 `lsof -ti:8080`，health UP）。

---

## 8. 与旧系统操作逻辑的一致性说明

旧 CMPP 工作流实例/任务查询以 Struts Action + 引擎表/自研表为主，节点隔离同样依赖显式 nodeId 归属与用户组授权；新系统在 Flowable 7 引擎表上以**只读 SQL 下推**优化实例监控列表，保留以下旧内核：

- 节点（类租户）显式归属与"显式 nodeId 优先、授权收口"；
- 设计时（流程定义/绑定/XML/版本）与运行时（实例/待办/审批/门户）双态分离；
- 灰度开关默认关，关闭时行为与历史一致，保证平滑迁移；
- admin 全量视角、普通用户 scope=2 本节点 / scope=3 本人的最宽数据范围语义。

本阶段**未改变任何操作入口、页面布局、接口契约与数据归属**，属于"在老系统清晰逻辑基础上的实现层优化"，符合"重构不等于完全重做、即使重做也要符合操作逻辑"的要求。

---

## 9. 诚实边界（不谎称覆盖）

1. **keyword 大小写口径**：旧 Java `String.contains` 大小写敏感；新 SQL `LIKE` 受库排序规则影响（通常 `utf8mb4_0900_ai_ci`/`general_ci` 大小写不敏感），匹配可能略宽，属搜索体验增强；如需严格敏感可改 `BINARY`，本阶段不擅自收紧。
2. **scope=3 未自动化**：demo_ops 角色为 data_scope=2，本阶段未改角色种子去构造 scope=3；`resolveInstanceStartUserFilter` 与旧 `listRowVisible` scope=3 分支同构，逻辑经代码审查与同口径映射表覆盖，端到端自动化留待后续。
3. **待办/已办未下推**：`todoTasks/doneTasks` 为 assignee 维度 `List`（无分页契约），保留 `taskNodeVisible` 内存谓词；若待办量增大，可后续用 Flowable TaskQuery/HistoricTaskInstanceQuery + ext 节点白名单下推（列入 14i）。
4. **当前页 N+1 仍在**：`instanceRow` 对当前页每条运行中实例查挂起态与当前任务（最多 pageSize 条），已从"全量命中"降到"仅当前页"；批量查询优化（一次查 runtime/task）列入 14i。
5. **非法 Long 参数的全局处理**：A09 初版使用超过 `Long.MAX_VALUE` 的节点 ID（`9999999999999999999`）触发 Spring 类型转换异常并被全局兜底为"系统繁忙"（非 400）；冒烟改用合法但不存在的 ID。参数类型不匹配统一 400 化属全局异常优化，影响面大，列入 14i，本阶段不擅自改动。
6. **Flowable 表只读**：Mapper 仅 SELECT，不写 `ACT_*` 引擎表；Flowable 版本升级时需回归列名（均为 7.0.1 标准列）。
7. **on 冒烟临时授权为测试夹具**：N09 向 `sys_user_node` 插入 demo_ops→19001 固定 id（`2139140000000000003`，remark=`SMOKE14H-TEMP-AUTH`），atexit 精确删除，未改 editor 角色权限、未给 demo_ops 增加写权限。
8. **截图数据自清**：159–161 演示实例/扩展由独立清理脚本删除并复核 0 残留；截图本身作为交付证据保留在 `冒烟截图-20261216/`。
9. **PortalLayout 与 AdminLayout 切换交互差异为既有设计**：运行时门户无刷新局部更新、设计时布局整页 reload，二者共用 `useNodeStore` 与同一 POST 端点；本阶段仅补截图验证，未统一两种交互（统一为无刷新属体验优化，列入 14i）。

---

## 10. 产物清单

- 代码：`WfInstancePageMapper.java`、`WfInstancePageMapper.xml`、`V24__wf_ext_defid_index_stage14h.sql`、`WorkflowServiceImpl.java`（改动）。
- 冒烟：`smoke_stage14h_instance_page_pushdown.py`、`smoke_stage14h_result_off.json`（17/17）、`smoke_stage14h_result_on.json`（26/26）。
- 截图：`159-阶段14h-admin实例监控SQL下推分页与关键词.png`、`160-阶段14h-demo_ops运行时scope2实例仅19002.png`、`161-阶段14h-admin运行时门户PortalLayout切换器联动.png`。
- 报告：本文件。
- 完整工程 zip：`CMPP全新重构工程-阶段14h-流程实例分页SQL下推与运行时门户补测-20261221.zip`（本地预构建，含可运行 jar 与全部历史阶段回归产物）。

---

## 11. 下一步建议（阶段14i 候选）

1. **待办/已办分页 SQL 下推**：TaskQuery/HistoricTaskInstanceQuery 结合 `wf_process_ext` 节点白名单，替代 `taskNodeVisible` 内存过滤，并补待办分页契约。
2. **instanceRow 当前页 N+1 批量优化**：批量查询运行中实例挂起态与当前任务，消除页内逐条查询。
3. **跨节点授权聚合视图**（承接 14g 候选 3）：`DataScopeHelper` 增加集合型 IN 行级方法，为多节点授权用户提供"我授权的所有节点"实例/待办/插件汇总，与 scope=2 当前节点视角可切换。
4. **设计时绑定对话框节点下拉化 + deploy 带 nodeId**（14f 遗留④）：节点输入接 `/system/node` 下拉/搜索，deploy 入口补 `checkNodeAccessible`，缩短"部署→绑定"两步。
5. **切换体验与参数健壮性**：AdminLayout 切换无刷新局部更新（对齐 PortalLayout）、停用节点存量会话提示、切 0 运行时门户空态引导、Long 参数类型不匹配统一 400。
6. **阶段14d 插件运行时遗留**：`exceptionids` 异常脚本 + 异常挂起/人工恢复（status=4 联动 Flowable 挂起）；ForEach/While/Or/And/Async 网关与 HTTP/File/Redis/XML/Text/Zip/QRCode/PinYin 执行器；设计器插件面板；邮件/短信/RTX 报警。
7. **阶段12 其余 P1**：资源分块续传、内置巡检 Job + 告警 + 前端 JS 日志、邮件/短信外发、2FA/SSO/短信、运行时资源/模板前台页、统一版本/表备份、动态发布状态机、`data_scope` 全量清洗、nonce/凭证审计切 Redis、Sa-Token 会话切 Redis（多实例一致性）。
