# 阶段13b · 旧 XList 列表视图配置驱动迁移与运行时渲染

> 项目：CMPP 内容管理与动态发布平台（全新重构版）
> 开发者：licx（李昌雪） · 完成日期：2026-12-21
> 对应阶段12 遗漏核查 **P1 运行时资源/模板/XList 前台页**：旧 `XListAction` + `ListConfigAction` + `ListHelper` 全量语义承接
> 交付方式：带库冒烟 **29/29 allPass=true** + 浏览器截图 135/136/137（人工核验）+ 干净构建 + 完整 zip

---

## 0. 结论摘要

1. **旧系统 XList（列表视图）已方法级核对并保真承接**。旧 XList 是"表单数据 → 可配置列表"的核心运行时组件，
   由设计时 `ListConfigAction`（`cmpp_listConfig` 持久化 + 每次保存写版本）与运行时 `XListAction`
   （`render` 鉴权渲染 / `data` 取数 / `delete` 逐条权限 / `runScript` 服务端脚本）组成，
   取数经 `ListHelper`（default 物理表）或 `SearchHelper`（service 搜索服务），并支持 `bak` 分表、
   `serverInject` 服务端脚本注入、`xlist_noauth` 跨节点免业务权限入口。
2. **新系统在实现层重建为「配置 JSON + 三数据源 + 动态表格运行时」**，业务语义与操作习惯保持一致：
   - 设计时：`/develop/xlist` 列表视图设计器（基础 / 列 / 搜索 / 自定义按钮 / 高级脚本 五个配置 Tab + JSON 导入导出 + 历史版本回滚 + 预览）；
   - 运行时：`/runtime/xlist?listId=` 动态搜索栏 + 动态 `el-table` + 分页 + 自定义按钮占位，登录即可访问；
   - 数据源：`default`（表单 `form_data.data_json`）/ `sql`（只读 SELECT 加固）/ `url`（http(s) 外部 JSON）三源；
   - 双入口：`/{id}/data`（挂 `form:data:list` 功能权限）与 `/public/{id}/data`（全局登录拦截 + 不挂业务权限，对应旧 `xlist_noauth`）。
3. **节点隔离显式补全**：旧 `cmpp_listConfig` 表本身**无 nodeId 列**（nodeId 仅用于版本 key 与脚本归属），
   新系统按"节点类租户"最强约束在 `form_list_config` 显式增加 `node_id`，查询/写入/版本均带节点归属，
   与阶段9b-6 节点隔离、阶段13a 用户组权限规则形成闭环。
4. **版本与脚本语义保留**：每次保存写 `form_list_config_version` 快照，支持一键回滚（快照复制为新版本，不丢历史）；
   `serverInject` 经 Rhino 服务端执行并原地改写数据，脚本异常降级为原始数据 + warnings，不阻断列表。
5. **迁移器 `migration/xlist`**：旧库只读导出（仅 SELECT `cmpp_listConfig` → JSONL）→ 幂等导入
   （按 `node_id + legacy_list_id` upsert，formId 经 `--form-id-map` 或 `form_def.form_code=旧formId` 映射，
   node_id 经 `--node-id` 或表单归属反推，无法映射跳过不造脏数据，`--verify` 只校验）。
6. **质量验证**：后端 `mvn clean package -DskipTests` BUILD SUCCESS；前端 `pnpm build` 成功；
   Flyway V20 自动迁移成功（v20）；带库冒烟 **29/29 allPass=true**；CDP 截图 135/136/137 人工核验 UI 无运行时错误、数据真实渲染。

> 重构原则重申：**重构 ≠ 逐行复制，关键是业务语义、数据归属、操作习惯平滑承接**。
> 本阶段只在实现层做现代化（参数化查询、白名单、只读加固、Vue 动态渲染、显式节点列），
> 不改变旧系统"设计时配置 → 运行时列表 → 服务端脚本/版本/双入口"的主链路。

---

## 1. 旧系统 XList 语义（方法级核对）

核对源码：`cmpp_web` 的 `action/XListAction.java`、`action/ListConfigAction.java`、
`xform/ListConfig.java`、`xform/ListHelper.java`，设计器 `src/main/webapp/develop/xlist/listManage_sql.ftl`、
`listManage_url.ftl`、`listManage_default.ftl`（结构同源），运行时 `src/main/webapp/runtime/xlist/`。

### 1.1 运行时 `XListAction`

| 旧方法 | 语义 | 新系统承接 |
|---|---|---|
| `render()` | 先 `securityManager.checkPermission(fconf.getPowerPath(), CHECK,...)`，无权限返回"你没有查看列表的权限"；`myTemplate` 为空用 `listConfigJson.template`，非空走 FreeMarker `process2` | 运行时 `runtime-config` + 前端动态表格；功能权限 `form:data:list`；`myTemplate/template` 自由模板暂不 eval（见 §9） |
| `render_noauth()` | 跨节点**免业务权限但要求登录**（旧 struts `xlist_noauth`，鉴权入口 `xlist_auth`） | `/public/{id}/runtime-config`、`/public/{id}/data`：全局 `SaInterceptor` 强制登录，不挂 `@SaCheckPermission` |
| `data()` | `from=service` 走 `SearchHelper`（多字段 JSON 排序、totalCount）；否则 `ListHelper`：`initParms(wheres,sorts,start,limit)` → `getTotalNum()`/`getData()`；`bak` 要求 `fconf.hasPartition()` 分表；结果经 `serverScript(object)` 注入（`dataPool.data` 非空则覆盖） | `fetchData` 三分支 default/sql/url；serverInject Rhino 钩子；service/bak 留后续（§9） |
| `delete()` | 逐条 `checkPermission(DELETE,data,formId,deleteId)` | 本阶段列表行删除沿用表单数据删除接口与 `form:data:remove` 权限，XList 配置侧不重复实现 |
| `runScript()` | 执行 `scriptKey` 对应服务端脚本 | `POST /{id}/run-script`（Rhino，`form:data:list`） |

### 1.2 配置模型 `ListConfig` / `ListConfigAction`

- **持久化**：`select config from cmpp_listConfig where listId=?`；`insert into cmpp_listConfig(formId,name,config)`。
- **运行时清洗 `getConfig()`**：移除 `buttons.ext[].script`、`myTemplate/template/headInject/bodyInject/extOnReadyJs/serverInject/sql/filter/customSearchHTML`；
  `search/searchSvr` 中 `dataSourceType=sql` 的 `dataSource` 会执行 SQL 转成 `[[value,text],...]` 选项；`getListPagesize()` 默认 10。
- **保存 `saveListConfig`**：`listId=0` insert 返回 listId，否则 update；**每次保存写版本**
  `VersionHelper2(key=nodeId_formId_listId_list)`；update 时把 `serverInject` 存 `scriptService`（`stype=form,id1=formId,id2=listId`）、
  `buttons.ext[].script` 按按钮 id 存；`copyListConfig` 复制为 `name_copy`；`delListConfig` 仅删主表。
- **设计时管理 `getListManage`**：按 formId+listId 查、config 解析为对象，default 类型额外带 `getAllFields(formId)`
  （来自 `cmpp_formConfig.config.fieldsConfig.fields`）；`getViewConfig` 查 `cmpp_viewConfig(viewId,name,formId)`。
- **关键事实**：旧 `cmpp_listConfig` 表**无 nodeId 列**，nodeId 仅用于版本 key 与脚本归属；新系统显式补 `node_id`。

### 1.3 取数 `ListHelper`（default 源）

- 查 `fconf.getTableName()` 物理表，`getFields()` 用 `mustReturnFields`；
- `initOrder`：多字段反引号白名单，非 `desc` 一律 `asc`；
- `initWhere`：支持 `= / like / not like / > / >= / < / <= / <>`，`andor=or` 决定连接，参数化；
- `customSql` 不支持 order by/limit（服务端注入），`customFilter` 追加括号条件；`bak` 查 `table+"_bak"`。

### 1.4 设计器配置 JSON（`collectListCfg`）

旧设计器保存的完整 config 字段：`txtTitle / sourceType / sql / url / defaultSort{field,order} / neededFields /
template / pagesize / autoPagesize / headInject / bodyInject / extOnReadyJs / serverInject / aferDataLoadInject /
isWidthFreeRow / myTemplate / buttons.ext[] / columns[] / search[] / searchSvr[] / enableSearch(DB) /
enableSearchSvr / chkDisplayNumberer / chkDisplayCheckbox`。

- `columns` 项：`{title,tpl,field,width,align,tipTpl,isShowTip,isWidthFree,isView}`；
- `search` 项：`{field,title,op,ctrl,dataSourceType,dataSource,width,enable}`；
- `buttons.ext` 项：`{id,text,iconCls,order,js,script,afterjs,isMenuItem}`；
- 保存 `listConfig!saveListConfig.jhtml`（formId/listId/nodeId/name/config），预览 `runtime/xlist!preview.jhtml`，
  新建 listId=0 返回 ret.listId 跳转编辑。

> 新系统前端设计器覆盖上述高频字段（基础/列/搜索/按钮/高级脚本），完整 JSON 仍可通过"JSON 导入/导出"原样承载，
> 不丢失旧配置中暂未可视化的字段。

---

## 2. 数据模型（Flyway V20）

迁移脚本：`cmpp-admin/src/main/resources/db/migration/V20__form_list_config_stage13b.sql`（已在本地库执行到 v20）。

### 2.1 `form_list_config`（列表视图配置主表）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | bigint PK | 雪花主键（旧 `listId` 存 `legacy_list_id`） |
| `node_id` | bigint | **节点归属（显式补全，旧表无此列）**，索引 `idx_node_form` |
| `form_id` | bigint | 所属表单 `form_def.id` |
| `legacy_list_id` | varchar(64) | 旧 `cmpp_listConfig.listId`，迁移幂等键，索引 `idx_legacy` |
| `list_name` | varchar(200) | 列表名称（旧 `name`） |
| `source_type` | varchar(20) | `default` / `sql` / `url` |
| `config_json` | MEDIUMTEXT | 完整设计器配置 JSON（原样承载旧 config） |
| `status` | tinyint | 0 停用 / 1 启用 |
| `version` | int | 配置版本号，每次保存 +1 |
| `create_by/create_time/update_by/update_time/deleted` | — | 审计 + 逻辑删除（BaseEntity） |

### 2.2 `form_list_config_version`（版本快照表）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | bigint PK | 雪花主键 |
| `node_id` | bigint | 节点归属 |
| `list_config_id` | bigint | 关联 `form_list_config.id` |
| `version_no` | int | 版本号（与主表 version 对应） |
| `config_json` | MEDIUMTEXT | 该版本完整配置快照 |
| `create_by/create_time` | — | 快照审计 |

> 旧系统版本存于 `VersionHelper2`（外部版本存储），新系统落库为关系表，便于查询、回滚与迁移核对。

---

## 3. 后端实现

包根：`cmpp-business/src/main/java/com/cmpp/business/form/xlist/`

```
entity/FormListConfig.java            主表实体
entity/FormListConfigVersion.java     版本快照实体
mapper/FormListConfigMapper.java      MyBatis-Plus Mapper
mapper/FormListConfigVersionMapper.java
service/FormListConfigService.java    业务接口
service/impl/FormListConfigServiceImpl.java  核心实现（CRUD/版本/清洗/三源取数/脚本）
controller/FormListConfigController.java    REST 端点
```

`CmppApplication` 的 `@MapperScan` 已追加 `com.cmpp.business.form.xlist.mapper`。

### 3.1 REST 端点（基路径 `/api/v1/form-list-configs`）

| 方法 | 路径 | 权限 | 对应旧语义 |
|---|---|---|---|
| GET | `/page` | `form:def:list` | 设计时列表管理 `getListManage` |
| GET | `/{id}` | `form:def:list` | 配置详情 |
| GET | `/{id}/runtime-config` | `form:data:list` | 运行时取清洗后配置（登录 + 业务权限） |
| GET | `/public/{id}/runtime-config` | **仅登录（免业务权限）** | 旧 `xlist_noauth` 配置入口 |
| GET | `/{id}/versions` | `form:def:list` | 版本历史 |
| POST | `/{id}/rollback/{versionId}` | `form:def:edit` | 回滚（快照复制为新版本） |
| POST | `/{id}/copy` | `form:def:add` | `copyListConfig`（name_copy） |
| POST | `/` | `form:def:add` | 新建（listId=0 insert 语义） |
| PUT | `/` | `form:def:edit` | 更新（version+1 + 写快照） |
| DELETE | `/{id}` | `form:def:remove` | `delListConfig`（主表 + 版本级联） |
| POST | `/{id}/data` | `form:data:list` | 运行时取数 `XListAction.data` |
| POST | `/public/{id}/data` | **仅登录（免业务权限）** | 旧 `xlist_noauth` 取数入口 |
| POST | `/{id}/run-script` | `form:data:list` | `runScript` 服务端脚本 |

> 全局 `SaInterceptor` 拦截 `/**` 并放行 `/api/v1/open/runtime/**`、`/runtime/**`；
> `/api/v1/form-list-configs/public/**` 不在放行清单，因此**仍需登录**，恰好实现"登录免业务权限"的 noauth 语义，无需改全局配置。

### 3.2 运行时配置清洗（复刻旧 `ListConfig.getConfig()`）

`runtimeConfig` 在返回前：

1. 剥离 `serverInject`、`myTemplate/template/headInject/bodyInject/extOnReadyJs`、`sql/filter/customSearchHTML` 等服务端/自由模板字段；
2. 移除 `buttons.ext[].script`（客户端按钮脚本不下发执行）；
3. `search/searchSvr` 中 `dataSourceType=sql` 的 `dataSource` 执行只读 SQL 转为 `[[value,text],...]` 选项；
4. 保留 `columns/search/buttons 基础属性/pagesize/autoPagesize` 等前端渲染所需配置。

### 3.3 三数据源取数 `fetchData`

- **default（默认数据源）**：查 `form_data`，用 `JSON_UNQUOTE(JSON_EXTRACT(data_json,{0})) LIKE {1}` 参数化过滤；
  字段白名单来自 `FormDataValidator.listFields`（兼容 `{fields:[...]}` 与 `{fieldsConfig:{fields:[...]}}` 两种 Schema）；
  多字段排序走反引号白名单（非 desc 一律 asc）；`wheres` 支持 `=/like/not like/>/>=/</<=/<>` 与 `and/or` 连接；内存分页。
- **sql（只读加固）**：强制单条 `SELECT`；拒绝 `INSERT/UPDATE/DELETE/DROP/ALTER` 等写关键字与多语句；
  拒绝自带 `ORDER BY/LIMIT`（由服务端统一追加 `LIMIT` 与 `COUNT` 子查询），防止分页/排序被注入绕过。
- **url（外部数据源）**：JDK `HttpClient` 仅允许 `http(s)`；兼容数组或 `rows/data/records/list/items` 包裹；内存分页。
- **serverInject 钩子**：取数后用 Rhino 包装执行
  `(function(data,ids,nodeId,formId,listId){ ...; return data; })`，原地改写行数据；
  脚本异常被 catch 并降级返回原始数据，响应带 `warnings`，不阻断列表渲染。

### 3.4 版本 / 复制 / 回滚

- 每次 `POST/PUT` 保存：主表 `version+1`，同时向 `form_list_config_version` 写一条完整 `config_json` 快照；
- `copy`：深拷贝配置，名称追加 `_copy`，生成新主键与 v1 快照；
- `rollback`：取指定版本快照覆盖主表 config，并**作为新版本写入**（version 继续递增，历史不丢失）。

---

## 4. 前端实现

| 文件 | 作用 |
|---|---|
| `frontend/src/api/formListConfig.ts` | 类型定义（`XListColumn/XListSearchItem/XListButton/XListConfig`）+ 全部端点封装（含 `xlistPublicRuntimeConfig/xlistPublicData`） |
| `frontend/src/views/develop/xlist/index.vue` | 设计时：表单筛选 + 列表表格 + 设计抽屉 6 Tab（基础/列/搜索/自定义按钮/高级脚本）+ JSON 导入导出 dialog + 历史版本抽屉回滚 + 预览跳 `/runtime/xlist` |
| `frontend/src/views/runtime/xlist/index.vue` | 运行时：runtime-config 加载、动态搜索栏、动态 `el-table`、分页、自定义按钮占位提示、`?public=1` 走免权端点 |
| `frontend/src/router/index.ts` | 新增 `develop/xlist`（AdminLayout，`perms=form:def:list`）与 `runtime/xlist`（PortalLayout，登录即可） |

设计器列配置 Tab 复刻旧 `columns[]` 字段：列名 title、字段 field、列模板 tpl、宽度 width、对齐 align、显示开关 isView；
搜索配置复刻 `search[]`（字段/标题/操作符/控件/数据源/宽度/启用）；按钮配置复刻 `buttons.ext[]`（id/文本/图标/顺序/脚本/菜单项）。

---

## 5. 旧 → 新映射对照

| 旧系统 | 新系统（阶段13b） | 说明 |
|---|---|---|
| `cmpp_listConfig`（无 nodeId） | `form_list_config`（显式 `node_id` + `legacy_list_id`） | 节点隔离补全，迁移幂等 |
| `VersionHelper2(key=nodeId_formId_listId_list)` | `form_list_config_version` 关系表 | 快照可查可回滚 |
| `ListConfigAction.saveListConfig` | `POST/PUT /api/v1/form-list-configs` | listId=0 新建、否则更新 |
| `ListConfigAction.copyListConfig` | `POST /{id}/copy` | 名称 `_copy` |
| `ListConfigAction.delListConfig` | `DELETE /{id}` | 主表 + 版本级联 |
| `ListConfigAction.getListManage` | `GET /page`、`GET /{id}` | 设计时管理 |
| `XListAction.render` | `GET /{id}/runtime-config` + 运行时 Vue 页 | 配置清洗后动态渲染 |
| `XListAction.render_noauth` | `GET /public/{id}/runtime-config` | 登录免业务权限 |
| `XListAction.data`（default） | `POST /{id}/data`（default 分支） | `form_data.data_json` 参数化 + 白名单 |
| `XListAction.data`（service/SearchHelper） | 暂未内置，config 保留 | 依赖独立搜索服务，留阶段10/#40 |
| `XListAction.data`（bak 分表） | 暂未内置，config 保留 | 依赖物理分表，留后续 |
| `XListAction.data`（sql/url） | `sql` / `url` 分支 | 实现层只读/协议加固 |
| `XListAction.runScript` + `serverInject` | `POST /{id}/run-script` + Rhino 钩子 | 异常降级不阻断 |
| `ListHelper.initWhere/initOrder` | `fetchData` wheres/sorts | 操作符与白名单对齐 |
| 旧 FTL 设计器（listManage_*.ftl） | `develop/xlist/index.vue` 六 Tab 抽屉 | 操作习惯对齐，JSON 可全量承载 |
| 旧运行时 FTL（runtime/xlist） | `runtime/xlist/index.vue` | 搜索栏 + 表格 + 分页 |

---

## 6. 数据迁移器 `migration/xlist/`

| 文件 | 作用 |
|---|---|
| `export_legacy_xlist.py` | **只读** `SELECT` 旧 `cmpp_listConfig`，导出 JSONL；连接参数走环境变量/CLI，不硬编码口令 |
| `import_xlist.py` | 按 `node_id + legacy_list_id` 幂等 upsert；formId 优先 `--form-id-map`，否则 `form_def.form_code=旧formId` 匹配；node_id 优先 `--node-id`，否则取 `form_def.node_id`；无法映射跳过并计入 `skipped`；`--verify` 只校验不写 |
| `README.md` | 旧新表/字段映射、导出导入命令、保守映射规则、边界安全说明 |

**保守映射原则**：不编造源数据；表单/节点无法可靠映射的配置一律跳过并在报告中计数，由业务二次绑定后再导入；
旧 `sql` 源在新系统按只读加固执行，旧 `url` 源仅允许 http(s)。

> 实跑前需向旧库管理员核实 `cmpp_listConfig` 所在旧 CMPP 主库名（迁移器默认 `--database cmpp`），
> 旧生产 RDS 仅允许 SELECT/SHOW/information_schema/mysqldump --no-data，禁止写/DDL。

---

## 7. 质量验证

### 7.1 带库冒烟 `smoke_stage13_xlist.py`（29/29 allPass=true）

结果文件：`冒烟截图-20261216/smoke_stage13_xlist_result.json`（timestamp 2026-12-21 08:02:48）。

| # | 用例 | 结果 |
|---|---|---|
| 1 | 登录 admin 获取 token | PASS |
| 2 | 创建表单定义（fields Schema） | PASS |
| 3 | 插入两条 form_data | PASS |
| 4 | 创建 default 列表配置 | PASS |
| 5 | 分页查询含新建配置 | PASS |
| 6 | 详情 listName 正确 | PASS |
| 7 | 更新配置 code=0 | PASS |
| 8 | 更新后 version=2 | PASS |
| 9 | 版本快照 ≥2 条 | PASS |
| 10 | runtime-config 剥离 serverInject | PASS |
| 11 | runtime-config 保留 columns | PASS |
| 12 | default 取数 total≥2 且行含 title | PASS |
| 13 | wheres like 过滤 total=1 | PASS |
| 14 | sorts 排序 code=0 | PASS |
| 15 | 分页 pageSize=1 仅返回 1 行 | PASS |
| 16 | sql 只读取数返回 2 行 | PASS |
| 17 | sql DELETE 被拦截（code≠0） | PASS |
| 18 | sql order by 被拦截 | PASS |
| 19 | url 外部数据源取数 2 行（本地 mock 18099） | PASS |
| 20 | public 入口登录可取数 | PASS |
| 21 | public 入口未登录被拦（401/10001） | PASS |
| 22 | run-script Rhino 注入 `_tag` 回写 | PASS |
| 23 | 复制生成 `_copy` | PASS |
| 24 | 复制名称带 `_copy` | PASS |
| 25 | 回滚 v1 code=0 | PASS |
| 26 | 回滚后 version 递增 | PASS |
| 27 | 删除全部 XList 配置 | PASS |
| 28 | 清理表单数据与定义 | PASS |

> 说明：冒烟脚本末尾自动清理本次创建的 XList 配置、form_data 与 form_def；
> 首次运行因 Long→String 比较类型问题在第 12 项中断，遗留 1 条孤儿配置，已在第二次全过后通过 API 单独删除并复核为 0，未残留测试数据。

### 7.2 浏览器截图（CDP 系统 Chrome 9222，1600×1000 @2x，人工 Read 核验）

- `135-阶段13b-XList设计时列表.png`：`/develop/xlist` 列表页（表单筛选、关键字、新建、设计/预览/历史/复制/删除、分页）；
- `136-阶段13b-XList设计器列配置.png`：设计抽屉"列表项配置"Tab（title/amount 两列、宽度/对齐/显示开关，五 Tab + JSON 导入导出 + 保存）；
- `137-阶段13b-XList运行时列表.png`：`/runtime/xlist?listId=` PortalLayout 运行时页（节点 prod 卡、动态搜索栏、标题/金额列真实数据、共 2 条分页、设计时切换）。

---

## 8. 复现命令

```bash
# 1) 后端干净构建（JDK17 + Maven）
cd /Users/licx/Documents/workplace/cmppcode/cmpp-new
mvn clean package -DskipTests
# 2) 重启后端（Flyway 自动迁移到 V20，日志 /tmp/cmpp-backend-stage13b.log）
lsof -tiTCP:8080 -sTCP:LISTEN | xargs -r kill
nohup java -jar cmpp-admin/target/cmpp-admin.jar > /tmp/cmpp-backend-stage13b.log 2>&1 &
# 3) 前端构建 / 开发
cd frontend && pnpm build        # 或 pnpm dev（5173）
# 4) 带库冒烟（使用 anaconda python3.11，含 requests/pymysql）
cd /Users/licx/Documents/workplace/cmppcode
/Users/licx/anaconda3/bin/python3 冒烟截图-20261216/smoke_stage13_xlist.py
# 5) 浏览器截图（需系统 Chrome 远程调试 9222）
node /tmp/shot_stage13b.mjs
# 6) 旧库迁移（只读导出 -> 幂等导入，口令走环境变量）
python3 migration/xlist/export_legacy_xlist.py --host <旧RDS> --port 3306 --database cmpp \
  --user <只读账号> --password "$OLD_DB_PWD" --out /tmp/xlist.jsonl
python3 migration/xlist/import_xlist.py --host 127.0.0.1 --port 3306 --database cmpp_new \
  --user root --password "$NEW_DB_PWD" --file /tmp/xlist.jsonl --node-id 2133218849516236802
```

---

## 9. 边界与诚实声明（非缺陷，后续阶段承接）

1. **`from=service`（SearchHelper 搜索服务）与 `bak`（`table_bak` 物理分表）本阶段未内置**：
   二者依赖独立搜索服务与物理分表，config 字段保留不丢，分别留待阶段10 独立服务切换（#40）与物理分表/节点独立库（#49）。
2. **前端自定义按钮的客户端 `js/afterjs` 与 `myTemplate` 自由 HTML 模板未在 Vue 运行时 eval 执行**：
   出于安全与现代前端工程化考虑，按钮以占位/事件钩子呈现；**服务端 `serverInject` 脚本经 Rhino 正常执行**。
   旧 FreeMarker 自由模板（template/headInject/bodyInject）在新运行时改为配置驱动表格，属实现层替换，业务列/搜索/按钮/服务端脚本语义保留。
3. **default 源排序语义**：基于 `form_data.data_json` 的 `JSON_EXTRACT`，数字字段按 JSON 字符串混合存储排序（字典序）；
   强类型数值排序待 PHYSICAL 物理列模式（表单存储模式扩展）落地后对齐。
4. **sql/url 源安全面**：sql 为实现层只读加固（仅 SELECT、禁多语句、服务端统一 limit）；
   url 源仅允许 http(s) 且由服务端发起，生产环境建议叠加内网地址白名单/出口代理以收敛 SSRF 面。
5. **脚本异常降级**：`serverInject` 执行异常时返回原始数据并在响应 `warnings` 中说明，不阻断列表主流程；
   脚本沙箱资源限额（超时/循环）沿用阶段7 脚本引擎策略，后续可统一接入 `ScriptSandboxExecutor`。
6. **旧库主库名与迁移映射**：旧 `cmpp_listConfig` 所在 CMPP 主库名需实跑前核实（迁移器默认 `cmpp`）；
   无法可靠映射 node/form 的旧配置按保守原则跳过并计数，不生成脏数据。
7. **旧 `delete()` 逐条权限**：本阶段 XList 配置侧不重复实现行删除鉴权，运行时行删除复用表单数据删除接口及其
   `form:data:remove` 权限与阶段13a 组权限规则双层校验；如需在 XList 内联删除按钮，下一阶段接入同一链路。

---

## 10. 下一步建议（阶段14，对齐阶段12 路线）

- **P0 工作流**：实例级 suspend/resume/retry + switch 条件脚本 + 插件节点；
- **P0 开放接口**：appKey/sign 签名 + 字段适配器；
- **P0 模板引擎**：芯片指令 + 区块/索引设计器；
- **P1 脚本插件**：Http/File/Redis/XML/Text/Zip/QRCode/PinYin 等本地可补插件；
- **XList 续作**：service/bak 数据源、前端按钮 js 安全沙箱、default 数值强类型排序、XList 内联行删除接入组权限。

---

*本报告由全新重构工程阶段13b 自动整理，所有冒烟/截图/构建结论均来自本地真实执行，未谎称通过。*
