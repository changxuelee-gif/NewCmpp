# 阶段14b · 旧 DataProvider 通用数据查询兼容（保真加固）与 Proxy 服务端代理安全重建（商用增强）

> 项目：CMPP 内容管理与动态发布平台（全新重构版）
> 开发者：licx（李昌雪） · 完成日期：2026-12-21
> 对应阶段12 遗漏核查 **旧 DataProviderAction 通用查询入口 / 旧 ProxyAction 服务端代理**
> 交付方式：带库冒烟 **30/30 allPass=true** + 浏览器截图 141/142/143（人工核验）+ 干净构建 + 完整 zip

---

## 0. 结论摘要

1. **DataProvider 是本阶段的"旧系统保真 + 实现层加固"核心**。旧系统真实存在通用数据查询入口
   `action/DataProviderAction.java`（`/runtime/dataProvider.jhtml` 与 `!getDataById.jhtml`），
   被 `struts.xml` 配在 `noAuthorityStack` 上，`NoAuthorizationInterceptor` 直接 `invoke()` **完全匿名放行**。
   本阶段完整保留 `nodeId/formId/from/fields/where/q/sorts/start/limit/callback/ext` 调用形态与
   `{totalCount,data:[...]}` 响应结构、JSONP 回调、`getDataById` 主键/业务键兼容；
   因新系统**没有 `frm_{formId}` 物理表**（表单数据统一落 `form_data.data_json`），
   旧 `from=db` 的裸字符串拼接 SQL 被安全映射为 `form_data` 的**字段白名单 + 参数化查询**，
   旧裸 `where/sorts` 做结构层危险关键字拦截、字段白名单与操作符白名单，值全部参数绑定。
2. **Proxy 是"安全重建"，不是旧系统平移——这一点必须诚实说明**。旧 `action/ProxyAction.java`
   （`/runtime/proxy.jhtml` 等四动作）**没有任何鉴权、没有 host 白名单、没有内网/协议限制**，
   是典型 SSRF 面（可被匿名用于探测内网、访问云元数据 `169.254.169.254`）。
   新系统保留旧 jhtml 的参数形态（GET 透传 query、`sendGet` params JSON、`sendPost` 表单、`image` 二进制透传），
   但**默认 `enabled=0` 关闭**，需管理员在节点级配置中显式启用并配置 host 白名单；
   强制 http/https、DNS 解析后拦截环回/内网/链路本地/组播、方法白名单、连接/读取超时、响应体体积上限、
   手动重定向逐跳校验、不转发调用方 Cookie/Authorization、每次调用只追加审计。
3. **节点类租户隔离延续**：`runtime_proxy_config` 显式带 `node_id`（`0`=全局默认），
   代理配置与两张审计表均按节点归属；DataProvider 查询经 `NodeEnvService.resolveNodeId`
   兼容雪花主键 / `node_code` / 旧 `old_id`，不跨节点放宽。
4. **双态操作习惯保留**：管理端（设计时）在 `/openapi/dataprovider` 调试页与 `/openapi/proxy` 配置页维护；
   运行时仍走旧 URL `/runtime/dataProvider.jhtml`、`/runtime/proxy.jhtml` 等，旧调用方无需改地址即可平滑迁移；
   旧 jhtml 在 `/runtime/**` 匿名放行由 Spring 安全链承接，**服务层再按 `enabled + allowAnonymous + StpUtil.isLogin()` 判定 401**，
   即"URL 层放行、业务层收口"，与旧 `noAuthorityStack` 形态对齐但补上了旧系统缺失的开关。
5. **质量验证**：后端 `mvn clean package -DskipTests` BUILD SUCCESS；前端 `pnpm build` 成功（dataprovider/proxy chunk 均产出）；
   Flyway **V22** 自动迁移成功（`success=1`）；带库冒烟 **30/30 allPass=true**；CDP 截图 141/142/143 人工核验 UI 真实、结果正确。

> 重构原则重申：**忠实旧系统逻辑与操作习惯，优化只在实现层**。旧 DataProvider 的调用形态与响应结构严格保真，
> 仅把"裸拼 SQL"这一实现方式替换为等价的安全参数化实现；旧 Proxy 本无安全边界，故明确定位为**商用安全增强重建**，
> 默认关闭、显式启用，绝不伪装成"旧系统本来就有白名单"。

---

## 1. 旧系统语义方法级核对

核对源码（`/Users/licx/Documents/workplace/cmppcode/cmpp_web/src/main/java/com/ifeng/cmpp/`）：

| 旧源码 | 方法/动作 | 真实语义 |
|---|---|---|
| `action/DataProviderAction.java` | `execute` | 必需 `nodeId/formId/fields`；`from=db` 直接拼 `select fields from frm_{formId} where/order by/limit`，仅弱防护拦 `update/insert/delete` 关键词；`from=service` 走 `SearchPlugin.getDataByQ`（`limit` 必填）；响应 `{totalCount,data:[...]}`，支持 `callback` JSONP 与 `ext` 第二参数 |
| `action/DataProviderAction.java` | `getDataById` | 走 `Form2Plugin.getData`，按数据 ID 取单条 |
| `action/ProxyAction.java` | `execute` | GET 透传除 `url` 外的 query 参数，服务端发起 HTTP 请求并回写响应 |
| `action/ProxyAction.java` | `sendGet` | `params` JSON 转 query string 后 GET 转发 |
| `action/ProxyAction.java` | `sendPost` | 表单方式 POST 转发 |
| `action/ProxyAction.java` | `image` | 二进制透传（旧硬编码 `image/jpg`、`Access-Control-Allow-Origin: *`） |
| `interceptor/NoAuthorizationInterceptor.java` | `doIntercept` | 直接 `invoke()`，**完全匿名放行**，不做登录/权限校验 |
| `resources/struts.xml` | `dataProvider` / `xadapter` | 挂 `noAuthorityStack`；`proxy` action 位于 `namespace=/runtime` 下无显式鉴权拦截器，Action 本身亦无鉴权代码 |

### 1.1 旧 DataProvider 调用形态（新系统保留）

```
GET/POST /runtime/dataProvider.jhtml
  ?nodeId=19001&formId=123&from=db&fields=title,amount
  &where=amount>150&sorts=amount desc&start=0&limit=20
  &callback=cb&ext=...
```

- `nodeId`：旧为节点 ID / 节点编码；新系统经 `NodeEnvService.resolveNodeId` 兼容雪花主键、`node_code`、`old_id`。
- `formId`：旧为 `frm_{formId}` 物理表后缀；新系统兼容 `form_def.id` → `form_code`（旧 formId）→ `table_name=frm_xxx`。
- `from=db`：旧直查物理表；新系统映射 `form_data.data_json`。
- `from=service`：旧走 Solr/搜索 `SearchPlugin`；新系统统一映射 `form_data` 关键字查询（搜索服务迁移边界见 §8.5）。
- `callback/ext`：旧 JSONP；新系统保留，回调名做正则白名单，`ext` 仅在合法 callback 下拼接且限长。

### 1.2 旧 Proxy 风险面（新系统安全重建）

旧 Proxy 匿名可达、无目标限制，可被用于：探测 `127.0.0.1`/内网段、访问云厂商元数据 `169.254.169.254`、
以服务器身份发起任意 HTTP 请求（SSRF）。新系统在**保留四动作 URL 与参数形态**的前提下，于服务层补齐：
节点级开关、host 白名单、协议白名单、DNS 解析后内网/环回/链路本地/组播拦截、方法白名单、超时与体积上限、
重定向逐跳校验、敏感头剥离、全量审计。

---

## 2. 数据模型（Flyway V22）

迁移脚本：`cmpp-admin/src/main/resources/db/migration/V22__dataprovider_proxy_stage14b.sql`

### 2.1 `runtime_proxy_config`（服务端代理配置，节点级；旧 Proxy 无此表，本阶段为商用安全增强）

| 列 | 说明 |
|---|---|
| `id` | 雪花主键 |
| `node_id` | 所属节点 `sys_node.id`；**0=全局默认配置** |
| `config_name` | 配置名称 |
| `enabled` | **0 关闭（默认，安全）/ 1 启用** |
| `allowed_hosts` | 允许目标 host JSON 数组：精确 `a.com` / 后缀 `.a.com` / 通配 `*.a.com` / 可带端口 |
| `allowed_methods` | 允许 HTTP 方法，逗号分隔，默认 `GET,POST` |
| `connect_timeout_ms` / `read_timeout_ms` | 连接/读取超时，默认 5000/10000ms |
| `max_bytes` | 响应体最大字节，默认 2097152（2MB） |
| `follow_redirects` | 0 不自动跟随（手动逐跳校验，更安全）/ 1 跟随，默认 0 |
| `allow_private_network` | 是否允许内网/环回目标，**仅本地联调，生产必须 0** |
| `allow_anonymous` | 旧 jhtml 入口是否允许匿名，默认 0（需登录；旧系统本匿名，此为收紧开关） |
| `remark` + 审计列 | 备注、创建/更新人时间、逻辑删除 `deleted` |

> 配置表用普通索引（沿用阶段14a V21 逻辑删除后唯一约束冲突的教训），节点内 `config_name` 唯一由服务层校验。

### 2.2 `runtime_proxy_call_log`（代理调用审计，只追加）

`id / node_id / client_ip / method / target_url / host / status_code / response_bytes / cost_ms / result(PASS/BLOCK/FAIL) / error_msg / create_time`，
索引 `(node_id,create_time)` 与 `result`。**只追加、不逻辑删除**，符合审计语义。

### 2.3 `data_provider_call_log`（DataProvider 查询审计，只追加）

`id / node_id / form_id / from_source(db/service) / fields / where_clause / q / start_offset / limit_size / total_count / cost_ms / client_ip / success / error_msg / create_time`，
索引 `(node_id,create_time)` 与 `form_id`。**只追加**。

> V22 已在本地库执行成功（`flyway_schema_history.version=22, success=1`）。

---

## 3. 后端实现

代码包：`cmpp-business/src/main/java/com/cmpp/business/runtimecompat/`（service 为具体类，非 `impl` 子包）。

### 3.1 DataProvider 兼容服务（保真 + 加固）

`service/DataProviderCompatService.java`（`@Service` 具体类）：

- **节点解析** `resolveNodeId`：雪花主键直命中 → `node_code` → `old_id`，统一返回雪花 `node_id`。
- **表单解析** `resolveForm`：`form_def.id` → `form_code`（旧 formId）→ `table_name = frm_xxx`，均限定节点归属与未删除。
- **字段白名单** `allowedFields`：从表单 `config_json.fields` 提取合法字段；请求 `fields` 逗号分隔裁剪，`id` 始终保留；`*` 表示全部合法字段。
- **where 安全解析** `applyWhere`：
  1. 字符串字面量先占位（避免值内 `and/or`、引号干扰结构切分）；
  2. 结构层危险关键字拦截（`update/insert/delete/drop/alter/union/select/--/#/;` 等）；
  3. 按 `and/or` 切分条件，字段名必须命中白名单，操作符限定 `=,!=,>,>=,<,<=,like,in,is null,is not null`；
  4. 值全部经 `QueryWrapper` 参数绑定，杜绝注入；`like` 值自动包 `%` 并转义通配符。
- **排序解析** `applySorts`：兼容裸 `id desc,title asc` 与 JSON 数组 `[{field,order}]`；字段白名单 + 方向仅 `asc/desc`，非法片段忽略。
- **分页**：`start/limit`，`limit` 上限由 `cmpp.dataprovider.max-limit`（默认 1000）约束；
  **`from=db` 且 `limit=0` 时强制默认 200** 防一次性拖库；**`from=service` 且 `limit=0` 忠实旧语义报错**（旧 SearchPlugin 要求 limit 必填）。
- **取数与展开**：统一查 `form_data`（`form_id` + `node_id` + `deleted=0`），`data_json` 解析后 `expandRow` 与列字段合并，按 `pickFields` 裁剪；
  `getDataById` 先按 `form_data.id` 再按 `biz_key` 兼容。
- **审计** `audit`：无论成败写 `data_provider_call_log`（含 where 摘要、命中总数、耗时、错误原因）。

### 3.2 Proxy 安全转发服务（商用增强重建）

`service/ProxyCompatService.java`（`@Service` 具体类）：

- **配置 CRUD**：分页（节点/名称/状态）、详情、创建（节点内名称唯一、`allowed_hosts` JSON 合法、启用时至少一个 host）、更新、逻辑删除。
- **安全转发** `forward(config, url, method, params, paramsJson, clientIp)`：
  1. **协议白名单**：仅 `http/https`，其余 `BLOCK`；
  2. **host 白名单** `matchesHost`：精确 / `.domain` 后缀 / `*.domain` 通配，可带端口；未配置或不匹配 `BLOCK`；
  3. **SSRF 防护** `isPrivateAddress`：DNS 解析后拒绝 loopback、anyLocal、linkLocal（含云元数据 `169.254.169.254`）、
     siteLocal（`10/172.16-31/192.168`）、multicast；`allow_private_network=1` 仅本地联调放行；
  4. **方法白名单**：`allowed_methods` 校验；
  5. **JDK17 HttpClient**：`connectTimeout`/`readTimeout` 生效；`followRedirects=0` 时**不自动跟随**，手动最多 3 跳且每跳重新做协议/白名单/内网校验；
  6. **体积上限**：`ofInputStream` 读到 `maxBytes+1` 即中止并标记 `truncated`；
  7. **敏感头剥离**：不转发调用方 `Cookie/Authorization`（与旧 HttpUtil 行为可能不同，属安全增强，见 §8.8）；
  8. **审计**：每次调用写 `runtime_proxy_call_log`，`PASS/BLOCK/FAIL` + 状态码/字节/耗时/原因。
- **在线测试** `test(id,url,method)`：管理端"测试"按钮复用 `forward`，返回 `ProxyResult`（`body` 字段 `@JsonIgnore`，仅输出 `bodyPreview` 文本）。

### 3.3 控制器（新 REST + 旧 jhtml 双入口）

`controller/DataProviderCompatController.java`：

- 新 REST（登录）：`POST /api/v1/runtime/data-provider/query`（`@RequestBody DataProviderQuery`）、
  `GET /api/v1/runtime/data-provider/get-by-id`。
- 旧 jhtml（`/runtime/**` 匿名放行，服务层只读加固 + 审计）：
  `GET|POST /runtime/dataProvider.jhtml`（execute）、`GET|POST /runtime/dataProvider!getDataById.jhtml`。
- JSONP：`callback` 名正则白名单（`^[A-Za-z_$][\w$]{0,63}$`），合法时输出 `callback(...)`；`ext` 仅在合法 callback 下拼接且限 200 字符；
  响应序列化使用 **Spring 注入的 `ObjectMapper`**（注册 JavaTimeModule，避免 `LocalDateTime` 序列化失败）。

`controller/ProxyCompatController.java`：

- 管理端（登录 + `open:interface:*` 权限）：
  `GET /api/v1/open/proxy-config/page`、`GET /api/v1/open/proxy-config/{id}`、`POST /api/v1/open/proxy-config`、
  `PUT /api/v1/open/proxy-config/{id}`、`DELETE /api/v1/open/proxy-config/{id}`、
  `POST /api/v1/open/proxy-config/{id}/test`、`GET /api/v1/open/proxy-config/call-logs/page`
  （字面量 `/call-logs/page` 优先于 `/{id}`，无路由冲突）。
- 新 REST 执行（登录）：`POST /api/v1/runtime/proxy/execute`（`{nodeId,url,method,params,paramsJson}`）。
- 旧 jhtml（匿名 URL 放行，服务内按 `enabled + allowAnonymous + StpUtil.isLogin()` 判定，未授权 401）：
  `/runtime/proxy.jhtml`（execute）、`/runtime/proxy!sendGet.jhtml`、`/runtime/proxy!sendPost.jhtml`、`/runtime/proxy!image.jhtml`；
  `image` 动作以二进制回写并设置 `Content-Type`（旧硬编码 `image/jpg`，新系统按上游响应类型透传，缺省 `application/octet-stream`）。

> 旧 jhtml 与阶段9b 既有 `OpenApiRuntimeController` 的 `/runtime/**` 通配共存：Spring 精确字面量路径优先匹配，启动与路由无冲突（已验证）。

### 3.4 启动类 MapperScan 修复（冒烟驱动）

首次启动报 `No qualifying bean of type 'ProxyConfigMapper'`：根因是 `cmpp-admin/.../CmppApplication.java` 的
`@MapperScan` 显式包列表不含新包 `com.cmpp.business.runtimecompat.mapper`（其余 business 子包均显式列出）。
已在 `openapi.mapper` 后追加该包。**后续新增 mapper 包必须同步加入 `@MapperScan`。**

### 3.5 冒烟驱动修复的真实缺陷

1. **JSONP 序列化 `LocalDateTime` 失败**：控制器内静态 `new ObjectMapper()` 未注册 JavaTimeModule，
   手动 `writeValueAsString` 序列化含 `createTime` 的 Map 抛 `Java 8 date/time type LocalDateTime not supported`。
   已改为构造注入 Spring 的 `ObjectMapper`（`@RequiredArgsConstructor`），三处序列化全部替换。
2. **冒烟断言误判（功能本身正确）**：`amount` 经 `expandRow` 的 `v.asText()` 变为字符串 `"200"`，
   断言 `==200` 失败，改为 `str(...)==="200"`；并给两页查询加 `sorts=id asc` 稳定顺序（默认 id DESC 致首页为 B）。
3. **冒烟脚本健壮性**：`proxy_exec()` 增加 `timeout` 形参（S19 曾传 `timeout=20` 致 TypeError 中断、cleanup 未执行），
   并 `atexit.register(cleanup)` 保证崩溃也清理。重跑 **30/30 allPass=True**。

---

## 4. 前端实现（Vue3 + TS + Element Plus）

- `src/api/runtimeCompat.ts`：`DataProviderQuery`、`ProxyConfig`、`ProxyResult` 类型与 DataProvider 查询/按 ID、
  Proxy 配置 CRUD/在线测试/审计、Proxy 执行全套端点。
- `src/views/openapi/dataprovider/index.vue`（新建）：节点 + 表单下拉（表单支持 filterable/allow-create 输入旧 formId/formCode）、
  from 来源切换、fields/where/q/sorts/start/limit/callback/ext 表单、**表格视图 / 原始 JSON 双 Tab**、
  结果元信息（totalCount/返回行数/耗时）、一键复制旧 jhtml URL。
- `src/views/openapi/proxy/index.vue`（新建）：配置列表（节点/名称/状态/白名单 Tag/方法/超时体积/匿名/操作）、
  编辑抽屉（host 动态行、方法多选、超时/体积/重定向、内网与匿名开关、备注）、**在线测试 dialog**（PASS/BLOCK 结果、状态码/耗时/字节/最终 URL/原因、bodyPreview）、
  调用审计抽屉（最近 100 条，结果 Tag、IP、原因）。
- `src/router/index.ts`：在 `openapi/adapter` 后新增 `/openapi/dataprovider`、`/openapi/proxy` 两条路由（`perms: open:interface:list`）。
- `src/layouts/AdminLayout.vue`：开放接口子菜单新增"数据提供者"（Grid 图标）、"服务端代理"（Promotion 图标）。

### 4.1 截图阶段修复的前端真实缺陷（重要）

首次 CDP 截图时 141 结果区为空、142 列表"暂无数据"，但后端接口用 Python 直连完全正常。根因：
`runtimeCompat.ts` 中 URL 误写为 `/api/v1/runtime/...`、`/api/v1/open/...`，而 `@/utils/request` 实例
`baseURL` 已是 `/api/v1`，axios 拼接后实际请求 `/api/v1/api/v1/...` 返回 404（页面内裸 `fetch('/api/v1/...')`
建数不受影响，造成"创建成功但列表空"的假象）。已将该文件 10 处 URL 统一去掉重复前缀（与全项目
`/forms/page`、`/system/...` 惯例一致），Vite HMR 热更新后重跑截图，141/142/143 全部正确渲染；
随后 `pnpm build` 重新产出 dist（exit 0）。

> 视觉延续阶段13b/14a 科技磨砂玻璃风格：卡片式布局、圆角、状态标签、空态/加载态/结果态完整，提示条诚实标注"默认关闭、SSRF 防护、生产必须关闭内网开关"。

---

## 5. 带库冒烟（30/30 allPass=true）

脚本：`冒烟截图-20261216/smoke_stage14b_dataprovider_proxy.py`（anaconda python3.11 + requests/pymysql，含线程内本地回显 HTTP 服务 `127.0.0.1:18080`，`/pixel.png` 返回 1×1 PNG）
结果：`冒烟截图-20261216/smoke_stage14b_result.json`（`allPass=true, passed=30, total=30`）

| 分组 | 用例 | 覆盖点 |
|---|---|---|
| 登录/校验 | S00–S01 | admin 登录取令牌；缺 nodeId 被拒 |
| DataProvider db | S02–S06 | 全字段查询 total≥2、行含 title/amount/id；fields 裁剪仅返回 title/id；where 安全解析 `amount>150` 命中 1 条；sorts `amount desc` 首行 200；start/limit 分页稳定 |
| 来源/注入 | S07–S09b | `from=service` q 关键字命中；service `limit=0` 忠实旧语义报错；SQL 注入结构被拦截；注入后表仍可正常查询 |
| 取数/JSONP/审计 | S10a–S13 | getDataById 按主键、按 biz_key 兼容；匿名旧 jhtml JSONP；匿名普通 JSON；DataProvider 审计落库 |
| Proxy 安全默认 | S14–S18 | 默认关闭 BLOCK；创建配置；白名单外端口 BLOCK；内网/环回拦截（allowPrivate=0）；非 http(s) 协议拦截 |
| Proxy 转发/旧入口 | S19–S23 | GET 代理成功 PASS；匿名 sendGet 旧 jhtml；匿名 sendPost 旧 jhtml；image 二进制透传；代理审计落库 |
| 管理/CRUD | S24–S25b | 管理接口未登录 401；配置更新；配置删除 |

冒烟自建固定测试数据（`form_def=8901400000000000001` form_code=`SMOKE14B`，`form_data=...011/...012` biz_key `SMOKE14B-BIZ1/BIZ2`，amount 100/200），
脚本开头与 `atexit` 均物理删除；`runtime_proxy_config` 走逻辑删除；两张审计表保留（审计语义）。
重跑后复核 `form_def/form_data/runtime_proxy_config` 中 `SMOKE14B` 业务行均为 **0**，`data_provider_call_log`/`runtime_proxy_call_log` 审计保留。

---

## 6. 浏览器截图（CDP 系统 Chrome 9222，1600×1000@2x，人工核验）

| 截图 | 内容 |
|---|---|
| `141-阶段14b-DataProvider通用数据查询.png` | `/openapi/dataprovider` 调试页：节点 19001、表单 SHOT14B 已选，结果区 `totalCount=2 · 返回 2 行 · 耗时 222ms`，表格展示 id/bizKey/status/createTime/updateTime/title/amount（截图标题 A/B、100/200） |
| `142-阶段14b-服务端代理安全配置.png` | `/openapi/proxy` 配置列表：节点 19001、配置名、启用绿标、白名单 `127.0.0.1:8080`、方法 GET,POST、5000/10000ms·1MB、匿名"允许"黄标、测试/编辑/删除操作，共 1 条 |
| `143-阶段14b-代理在线测试与审计.png` | 在线测试 dialog：目标 `http://127.0.0.1:8080/actuator/health`，GET，结果 **PASS**、状态码 200、耗时 131ms、字节 15、最终 URL，bodyPreview `{"status":"UP"}` |

截图脚本：`/tmp/shot_stage14b.mjs`（Node v22 内置 WebSocket/fetch，页面内同源 fetch 登录与建数、CDP 截图、Node 端直连 8080 清理）；
截图演示数据由 `/tmp/shot14b_data.py prep|clean` 准备/清理（截图后已物理删除，复核为 0）。

---

## 7. 复现命令

```bash
# 1) 后端构建（本机注意：全局 CLASSPATH 被 JDK8 tools.jar 污染会导致 MavenCli ClassNotFoundException，需 unset；JAVA_HOME 指向 JDK17）
cd cmpp-new
export JAVA_HOME=/usr/local/Cellar/openjdk@17/17.0.19/libexec/openjdk.jdk/Contents/Home
unset CLASSPATH
sh "/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" clean package -DskipTests

# 2) 启动（数据库/Redis 口令通过环境变量注入；Flyway 自动执行 V22）
export CMPP_DB_URL='jdbc:mysql://127.0.0.1:3306/cmpp_new?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&createDatabaseIfNotExist=true'
export CMPP_DB_USER=root CMPP_DB_PASSWORD='<本地库口令>' CMPP_REDIS_HOST=127.0.0.1 CMPP_REDIS_PORT=6379 CMPP_REDIS_PASSWORD=
export CMPP_CAPTCHA_ENABLED=false
java -jar cmpp-admin/target/cmpp-admin.jar

# 3) 前端构建
cd frontend && pnpm build

# 4) 带库冒烟（anaconda python3.11，含 requests/pymysql；脚本内自建本地回显 HTTP 服务）
/Users/licx/anaconda3/bin/python3 ../../冒烟截图-20261216/smoke_stage14b_dataprovider_proxy.py

# 5) 浏览器截图（系统 Chrome 以 --remote-debugging-port=9222 启动；先 prep 演示数据）
/Users/licx/anaconda3/bin/python3 /tmp/shot14b_data.py prep
node /tmp/shot_stage14b.mjs
/Users/licx/anaconda3/bin/python3 /tmp/shot14b_data.py clean
```

---

## 8. 边界与诚实声明（不夸大完成度）

1. **Proxy 为安全重建而非旧系统平移**：旧 `ProxyAction` 本无鉴权/白名单/内网限制（SSRF 面）；新系统默认 `enabled=0`，
   白名单、内网/环回/云元数据拦截、超时体积上限、审计均为**商用安全增强**，需管理员显式启用。旧 jhtml 参数形态保留，但安全语义收紧。
2. **SSRF 防护存在 DNS TOCTOU / DNS rebinding 理论窗口**：当前为"DNS 解析后校验 IP 再连接"，严格防 rebinding 需自定义 DNS resolver
   固定解析 IP 直连（校验与连接使用同一地址），列为后续增强；生产环境务必保持 `allow_private_network=0` 与最小白名单。
3. **`allow_private_network=1` 仅用于本地联调**：开启后放行环回/内网目标，生产必须关闭；冒烟 S17 已验证关闭时内网被 BLOCK。
4. **旧 JSONP 有 XSSI/可执行 JS 风险**：`callback/ext` 虽做回调名白名单与长度限制，仍建议新集成方使用新 REST（`/api/v1/runtime/data-provider/query`）；
   旧 jhtml JSONP 仅为平滑兼容保留。
5. **`from=service` 搜索源未迁移旧 SearchPlugin**：旧系统 `from=service` 走 Solr/搜索服务 `SearchPlugin.getDataByQ`；
   新系统统一映射到 `form_data` 关键字查询（阶段9b-5a 已重建本地索引引擎，后续可按节点接入搜索适配），搜索服务物理拓扑仍在阶段10/#49 跟踪。
6. **旧 `common.docsysform` / `common.columnsysform` 转换脚本正文仍待迁移**：阶段14a 已在 `open_field_adapter.in_script_key` 预留元数据，
   旧脚本正文只读导出与幂等导入完成后可直接挂接（与本阶段 DataProvider 出参适配协同）。
7. **DataProvider 匿名旧 jhtml 的生产收紧建议**：`/runtime/dataProvider.jhtml` 经服务层只读加固（白名单/参数化/分页上限）与审计，
   但 URL 层仍匿名放行；生产建议经 API 网关鉴权或复用阶段14a 应用凭证 HMAC 签名收紧，避免匿名批量拉取。
8. **Proxy 不转发调用方 `Cookie/Authorization`**：与旧 `HttpUtil` 可能透传调用方头的行为不同，属安全增强（防止凭证被转发到白名单外/第三方）；
   若旧业务依赖服务端代理携带特定头，需在配置层显式增加受控头白名单（后续增强）。
9. **`from=db` 实现层加固说明**：旧系统直接拼接 `frm_{formId}` 物理表 SQL；新系统无该类物理表（数据落 `form_data.data_json`），
   故等价映射为白名单参数化查询，**调用形态、响应结构、分页/排序/JSONP 语义保持一致**，但底层 SQL 不再是裸拼，属实现层安全加固而非逻辑重做。
10. **审计表只追加保留**：冒烟与截图产生的 `data_provider_call_log`/`runtime_proxy_call_log` 记录按审计语义保留，不随演示数据清理；
    截图临时代理配置已物理删除、冒烟业务表单数据已脚本内物理删除。
11. **`image` 动作 Content-Type 透传**：旧系统硬编码 `image/jpg` 且 `Access-Control-Allow-Origin: *`；新系统按上游响应类型透传、缺省 `application/octet-stream`，
    不再无条件 `*` 跨域，属安全收紧；如旧前端依赖跨域图片直链，需在网关/前端同源代理层适配。

---

## 9. 本阶段产物清单

**后端（cmpp-new/cmpp-business/src/main/java/com/cmpp/business/runtimecompat/）**
- `entity/ProxyConfig.java`、`entity/ProxyCallLog.java`、`entity/DataProviderCallLog.java`
- `mapper/ProxyConfigMapper.java`、`mapper/ProxyCallLogMapper.java`、`mapper/DataProviderCallLogMapper.java`
- `dto/DataProviderQuery.java`、`dto/ProxyResult.java`
- `service/DataProviderCompatService.java`、`service/ProxyCompatService.java`
- `controller/DataProviderCompatController.java`、`controller/ProxyCompatController.java`
- 启动类修复：`cmpp-admin/src/main/java/com/cmpp/admin/CmppApplication.java`（`@MapperScan` 追加 `runtimecompat.mapper`）
- 迁移：`cmpp-admin/src/main/resources/db/migration/V22__dataprovider_proxy_stage14b.sql`

**前端（cmpp-new/frontend/src/）**
- `api/runtimeCompat.ts`（类型与全套端点，已修正重复 `/api/v1` 前缀）
- `views/openapi/dataprovider/index.vue`、`views/openapi/proxy/index.vue`
- `router/index.ts`（两条路由）、`layouts/AdminLayout.vue`（开放接口子菜单两条）

**测试与文档**
- `冒烟截图-20261216/smoke_stage14b_dataprovider_proxy.py`、`smoke_stage14b_result.json`（30/30）
- `冒烟截图-20261216/141-阶段14b-DataProvider通用数据查询.png`、`142-阶段14b-服务端代理安全配置.png`、`143-阶段14b-代理在线测试与审计.png`
- 本报告：`cmpp-new/docs/阶段14b-DataProvider兼容与Proxy安全重建.md`

---

## 10. 下一步建议（阶段14c 候选）

1. **工作流实例级运维**（阶段12 P0）：基于 Flowable `RuntimeService` 实现实例 suspend/resume、失败重试（`changeActivityStateBuilder`）、
   switch 条件脚本节点与插件节点，补齐旧系统工作流运行时操作链。
2. **旧 jhtml 兼容入口继续盘点**：在 DataProvider/Proxy 之后，按阶段12 矩阵迁移其余高频旧 action 的 `/runtime/*.jhtml` 兼容入口（只读优先、写操作走鉴权与审计）。
3. **nonce/凭证审计切 Redis**：阶段14a 内存 nonce 与 Sa-Token 内存 DAO 同边界，多实例部署前切 Redis（并入阶段10/#40 高可用）。
4. **DataProvider `from=service` 搜索适配**：对接阶段9b-5a 本地索引引擎或节点 Solr 物理适配（#54），恢复旧 SearchPlugin 语义。
5. **Proxy 增强**：自定义 DNS resolver 固定 IP 直连消除 rebinding 窗口、受控请求头白名单、代理目标缓存与限流。
6. **旧转换脚本迁移**：`common.docsysform/common.columnsysform` 正文只读导出 + 幂等导入，挂接阶段14a `in_script_key`。
7. **23 个脚本插件补齐**（阶段12 P1）：Http/File/Redis/XML/Text/Zip/QRCode/PinYin 等本地可补插件，丰富脚本中心能力。
