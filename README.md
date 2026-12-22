# CMPP 内容管理与动态发布平台（全新重构版 · 交付总览）

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![CI](https://github.com/changxuelee-gif/NewCmpp/actions/workflows/ci.yml/badge.svg)](https://github.com/changxuelee-gif/NewCmpp/actions/workflows/ci.yml)
[![Gitee 镜像](https://img.shields.io/badge/Gitee-yrCode%2Fnew--cmpp-red)](https://gitee.com/yrCode/new-cmpp)

> 开发者：licx（李昌雪） · 2026-12
> 仓库：**NewCmpp** ｜ GitHub：<https://github.com/changxuelee-gif/NewCmpp> ｜ Gitee：<https://gitee.com/yrCode/new-cmpp>
> 安全：仓库不含任何真实生产口令与迁移导出数据；旧库连接经环境变量 / CLI 参数传入，`migration/**/output/` 不入库；默认账号与 `deploy/.env.example` 中的口令仅用于本地演示，生产部署务必更换。
> 定位：以旧版 CMPP 内容管理 / 可视化表单 / 动态发布平台的**多年迭代业务逻辑为蓝本**，在保留「**节点（类租户）隔离 + 设计时 / 运行时双态**」核心语义的前提下，脱离老旧代码与缺失第三方 jar，采用现代主流技术栈 **greenfield 全量平移重构**。优化只发生在实现层（框架、存储、部署、可观测），**不改变旧系统的操作链与数据归属语义**，以保证平滑迁移。

---

## 一、项目简介

旧 CMPP 是一套运行多年的企业级内容管理与动态发布平台，包含可视化表单设计器、自研工作流、脚本沙箱、多套动态发布、SolrCloud 检索、图片处理、KV 配置、素材订阅回放、节点物理环境等能力。本次重构**不做旧代码修补，而是在业务等价前提下彻底重写**，并已按阶段完成从骨架、节点双态闭环到全量操作链审计与运行时深化（阶段 18b）的交付。

**当前交付状态：阶段 1 – 18b 全部完成**（阶段 11 总验收 → 阶段 12 全量比对审计 → 阶段 13 权限/XList → 阶段 14 开放接口与工作流节点隔离 → 阶段 15–17 节点入口 / 根节点管理 / 运行时动态菜单 → 阶段 18 全量操作链审计与资源中心 → 阶段 18b 脚本执行日志）。阶段 10 旧独立服务真实下线（#40）与物理拓扑远程验证（#49）依赖生产 / 预发窗口，见第十一节。

- 后端：Spring Boot 3.3.5 + JDK 17 + MyBatis-Plus 3.5.9 + Sa-Token 1.39.0 + Flowable 7.0.1 + FreeMarker + Rhino + MySQL 8 + Redis 7 + Flyway
- 前端：Vue 3.5 + TypeScript 5 + Vite 5 + Element Plus 2.8 + Pinia + Vue Router 4 + Axios + bpmn-js
- 部署：Docker Compose 一键编排（MySQL / Redis / MinIO / 后端 / Nginx，Solr 可选 profile），另提供本地开发模式与一键 `install.sh`
- 工程：Maven 多模块模块化单体（7 个模块），包级边界清晰，可平滑拆分微服务
- 质量：阶段 11 基线 **24 个冒烟结果文件、665/665 项断言全部通过**（含 71/71 只读巡检）；阶段 12–18b 逐阶段带库冒烟（节点隔离 off/on 双模式）与浏览器截图均通过，详见 [`docs/`](docs/) 各阶段报告；后端 `mvn clean package` 与前端 `pnpm build` 均通过

> 本仓库为**可运行、可演示、可继续迁移数据的完整工程**，不是 MVP 骨架。旧生产库的只读盘点、12 个域的迁移器、部署下线手册与逐阶段冒烟/截图/报告均在仓库与交付包中。

---

## 界面预览

> 以下为本地冒烟 / 验收环境实拍（演示账号与演示节点数据，不含真实口令或密钥）；完整 **179 张**截图索引与脱敏说明见 [`docs/screenshots/README.md`](docs/screenshots/README.md)。

**深蓝磨砂登录页**（admin 演示账号 + 图形验证码）

![深蓝磨砂登录页](docs/screenshots/01-登录页.png)

**拖拽式可视化表单设计器**

![可视化表单设计器](docs/screenshots/09-可视化表单设计器.png)

**bpmn-js 流程设计器**（节点属性 / 连线条件 / XML 预览）

![流程设计器](docs/screenshots/17-流程设计器-节点属性.png)

**根节点管理工作台**（节点卡片 + 设计时 / 运行时双入口）

![根节点管理工作台](docs/screenshots/170-阶段16-根节点管理工作台全貌.png)

**运行时动态菜单**（节点配置驱动 + 底部固定功能分区）

![运行时动态菜单](docs/screenshots/181-阶段17-底部固定菜单跳转待办审批.png)

**运行时资源中心**（文件夹树 / 面包屑 / 在线编辑）

![运行时资源中心](docs/screenshots/184-阶段18a-运行时资源中心全貌.png)

---

## 二、核心设计原则：忠实旧系统，不瞎搞

重构全程坚持以下不可动摇的语义，现代实现只做等价替换：

1. **节点即业务隔离边界（类租户）**：旧系统通过「节点」区分不同站点/业务线，新系统以 `sys_node` + 业务表 `node_id` 归属 + 节点上下文（`NodeContextController`）+ 数据权限拦截（`dataScopeHelper`）完整保留；`node_code / old_id` 仅作展示与旧库映射，运行时统一解析为雪花主键。
2. **每个节点都有设计时与运行时双态**：
   - **设计时（Develop）**：面向开发/设计人员，集中在后台 `/system/*`、表单设计器、流程设计器、脚本编辑器、节点门户配置、节点物理环境/数据源/Solr 配置等；
   - **运行时（Runtime）**：面向具体业务操作人员，集中在 `/runtime/*` 与节点运行时门户 `/portal/home`（节点菜单、欢迎页、更新日志、待办、表单填报、内容、消息、检索）；
   - 双态同源：同一节点的菜单/门户配置在设计时维护、在运行时消费，`node_portal_config` 与节点初始化（`NodeInitService`）保证新节点开箱即用。
3. **显式 nodeId 归属 + 用户组授权 + 双拦截器鉴权**：登录态（Sa-Token）、功能权限（`@SaCheckPermission`）、节点数据权限（`data_scope`）三层叠加；普通用户访问未授权节点返回 `10003`，admin 放行，越权在冒烟中实测拦截。
4. **旧操作链先还原、再优化**：节点物理环境（NodeEnv）、动态数据源（master/slave 适配层）、FreeMarker 环境指令、Solr 物理适配、独立服务切换/下线均先对齐旧 `NodeEnvService / dynamicconfig / solrcloud / CmppRT` 语义，再做现代实现；外部物理服务默认关闭、优雅降级，不凭空造服务。

---

## 三、技术栈

| 层 | 选型 | 版本 | 说明 |
|---|---|---|---|
| 语言 | Java | 17 (LTS) | 兼容 21 |
| 框架 | Spring Boot | 3.3.5 | Jakarta EE 命名空间 |
| ORM | MyBatis-Plus | 3.5.9 | 雪花 ID、逻辑删除、审计填充、分页插件 |
| 鉴权 | Sa-Token | 1.39.0 | 登录态、RBAC、StpInterface 权限聚合 |
| 工作流 | Flowable | 7.0.1 | BPMN 部署/候选组/会签/委派/转办/认领/归档 |
| 模板 | FreeMarker | 随 Boot 管理 | 节点级环境指令（env 标签） |
| 脚本 | Rhino | 随工程依赖 | 安全沙箱 + 内置只读插件 + 版本管理 |
| 数据库 | MySQL | 8.0 | utf8mb4，Flyway V1–V18 版本化建表 |
| 缓存 | Redis | 7.x | 验证码、会话、缓存（生产可切 Redis 持久会话） |
| 检索 | 本地索引引擎（默认）+ Solr REST（可选） | — | 不引 SolrJ，core 命名忠实旧 `nodeId_{nodeId}_from_*` |
| 接口文档 | Knife4j + OpenAPI3 | 4.5.0 | `/doc.html` 在线调试 |
| 前端框架 | Vue | 3.5 | Composition API + `<script setup>` |
| 语言 | TypeScript | 5.x | 全量类型约束 |
| 构建 | Vite | 5.x | 秒级冷启动、按需分包 |
| UI 库 | Element Plus | 2.8 | 科技磨砂玻璃主题定制 |
| 流程设计器 | bpmn-js | 随 frontend 依赖 | BPMN 可视化设计与 XML 保存 |
| 状态/路由 | Pinia / Vue Router | 2 / 4 | 登录态持久化、路由守卫 |
| 部署 | Docker Compose | v2 | 单机一键，Nginx 反代 + SPA 回退，Solr 可选 profile |

---

## 四、模块结构

```
cmpp-new/
├── pom.xml                         # 父 POM：统一依赖版本、7 个模块聚合
├── README.md                       # 本交付总览
├── cmpp-common/                    # 通用层：Result/PageResult/异常/BaseEntity/常量
├── cmpp-framework/                 # 框架层：MP 配置、Redis、CORS、Knife4j、全局异常、Sa-Token、Jackson
├── cmpp-auth/                      # 认证域：验证码、登录/登出、当前用户信息
├── cmpp-system/                    # 系统域：用户/角色/菜单/节点/用户组/节点授权/节点上下文/门户配置/审计
├── cmpp-business/                  # 业务域（14 个包）：
│   ├── form/        可视化表单引擎与 frm_* 数据迁移
│   ├── workflow/    Flowable 工作流 + 旧 WorkFlow 语义/实例迁移
│   ├── script/      Rhino 脚本沙箱、插件、调试、版本
│   ├── content/     内容采编与状态机
│   ├── resource/    资源上传/目录/统计（分块续传、CDN 回推预留）
│   ├── publish/     模板、动态发布页、运行时渲染、发布监控
│   ├── search/      本地索引引擎 + Solr REST 物理适配
│   ├── subscription/ 数据订阅源/订阅关系/推送日志/回放
│   ├── openapi/     开放接口定义/鉴权/调用日志/运行时网关
│   ├── schedule/    定时调度任务、监控指标、趋势
│   ├── message/     平台站内消息
│   ├── nodeenv/     节点物理环境、FreeMarker env、动态数据源适配层
│   ├── portal/      运行时门户聚合（表单/消息/内容/检索/待办）
│   └── monitor/     业务健康监控
├── cmpp-admin/                     # 启动模块：入口、application.yml、Flyway V1–V26
├── frontend/                       # Vue3 前端（57 个页面、22 个 API 模块）
│   └── src/views/                  # login/dashboard/system/form/workflow/script/
│                                   # publish/resource/search/subscription/openapi/
│                                   # schedule/message/monitor/portal/content
├── migration/                      # 14 个域的旧库迁移器（只读导出 + 幂等导入）
│   ├── form/ node-message/ node-portal/ openapi/ publish/ resource/
│   ├── schedule/ script/ subscription/ user/ usergroup/ workflow/
│   └── authority/ xlist/            # 阶段13 旧权限路径与 XList 配置迁移
├── deploy/                         # docker-compose、Dockerfile、install.sh、nginx、solr 初始化
└── docs/                           # 接口说明、阶段方案与下线手册
```

**依赖方向（无循环依赖）**：

```
cmpp-admin → cmpp-auth → cmpp-system → cmpp-framework → cmpp-common
          ↘ cmpp-business → cmpp-framework
```

---

## 五、快速开始

### 5.1 方式 A：Docker Compose 一键部署（推荐演示 / 交付）

前置：Docker Desktop（含 Compose v2）、JDK 17、Maven 3.9+、Node 20/22、pnpm 9。

```bash
cd cmpp-new
bash deploy/install.sh              # 后端 mvn package + 前端 pnpm build + 生成 .env + compose 启动 + 健康检查
# 可选：同时启动本地 Solr 单机（默认不启动，无 Solr 平台照常运行）
bash deploy/install.sh --with-solr
```

启动完成后：

| 入口 | 地址 | 说明 |
|---|---|---|
| 前端首页 | http://localhost | Nginx 托管 `frontend/dist` |
| 后端 API | http://localhost:8080 | 直连后端 |
| 接口文档 | http://localhost:8080/doc.html | Knife4j 在线调试（OpenAPI3） |
| MinIO 控制台 | http://localhost:9001 | `cmppminio / CmppMinio@2026`（演示口令，生产必改） |
| Solr 控制台（可选） | http://localhost:8983/solr | 仅 `--with-solr` 或 `--profile solr` 时启动 |

> 生产环境请修改 `deploy/.env` 中全部默认密码（MySQL/Redis/MinIO/Solr），通过 HTTPS 网关暴露，并按 `docs/阶段10d-独立服务切换与下线手册.md` 灰度切换旧独立服务。

### 5.2 方式 B：本地开发模式

**1) 准备 MySQL 8 与 Redis 7**（可仅启动依赖容器）：

```bash
docker compose -f deploy/docker-compose.yml up -d mysql redis
```

**2) 后端**：

```bash
export JAVA_HOME=/path/to/jdk-17
mvn -DskipTests clean package
java -jar cmpp-admin/target/cmpp-admin.jar
# 或 mvn -pl cmpp-admin spring-boot:run
```

首次启动 Flyway 自动建表（`cmpp_new` 库，连接串带 `createDatabaseIfNotExist=true`），并由 `DataInitRunner` 写入种子数据。本地联调可设 `CMPP_CAPTCHA_ENABLED=false` 关闭验证码。

**3) 前端**：

```bash
cd frontend
pnpm install
pnpm dev        # http://localhost:5173 ，/api 与 /upload 已代理到 8080
```

### 5.3 默认账号

| 账号 | 密码 | 角色 | 说明 |
|---|---|---|---|
| `admin` | `Admin@123` | 超级管理员 | 首启自动写入，BCrypt 加密，**首次登录后请立即改密** |
| `demo_ops` | `Demo@123` | 编辑（editor） | 冒烟演示账号，仅授权部分节点，用于越权负例验证 |

登录需图形验证码（Redis 一次性，5 分钟过期）；本地联调设置 `CMPP_CAPTCHA_ENABLED=false` 可关闭。

---

## 六、已交付业务能力（阶段 1 – 18b）

| 阶段 | 能力 | 关键产物 |
|---|---|---|
| MVP / 阶段1 | 工程骨架、认证权限、多节点、表单 MVP、内容、资源、模板、监控、Docker 部署 | 7 模块骨架、Flyway、Knife4j |
| 阶段2 | 拖拽表单设计器、动态填报/数据列表、Flowable 工作流审批闭环、bpmn-js 设计器 | form/designer、workflow |
| 阶段3 | 设计器增强（会签/候选组/监听器/版本回滚/绑定表单）、旧 12 套 WorkFlow→BPMN+DI 迁移转换器 | migration/workflow |
| 阶段4 | 权限与组织底座：注解鉴权、数据权限、操作/登录日志、改密、在线用户、菜单角色页 | system 域 |
| 阶段5 | 表单引擎完整化 + `frm_*` 历史数据迁移（JSON 混合存储） | migration/form |
| 阶段6 | 工作流语义补全：候选用户/会签/委派/转办/认领/归档/停用启用、旧实例迁移 | workflow Stage6 |
| 阶段7 | 脚本引擎重建：Rhino 沙箱、内置只读插件、在线调试、版本管理 | script 域 |
| 阶段8 | 运行时前台 + 模板动态发布（FreeMarker 渲染、发布页、访问日志/统计、缓存） | publish 域 |
| 阶段9 | 平台支撑：定时调度与监控指标、资源上传、开放接口、数据订阅、站内消息、节点环境、本地搜索 | schedule/resource/openapi/subscription/message/nodeenv/search |
| 9b-2 | 资源上传全量平移（分块续传、目录、统计、CDN 回推预留） | migration/resource |
| 9b-3 | 开放接口全量平移（接口定义、鉴权、调用日志、运行时网关） | migration/openapi |
| 9b-4 | 数据订阅全量平移（订阅源/关系/推送日志/回放） | migration/subscription |
| 9b-5a | 搜索子域本地重建：本地索引引擎 + 索引管理 + 运行时检索 | search 本地引擎 |
| 9b-6 | **节点多租户隔离 + 设计时/运行时双态闭环**：节点上下文、运行时门户、节点初始化 | node-portal |
| 9b-6b | 用户组与节点授权 | migration/usergroup |
| 9b-6b-2a | 菜单权限过滤 + `data_scope` 灰度执行层 | 数据权限 |
| 9b-6b-2b | 运行时业务页迁入 `/runtime`（表单/待办/消息/内容/检索） | portal/runtime |
| 9b-6b-2c | 旧用户迁移 + 旧哈希登录兼容（校验通过后升级 BCrypt） | migration/user |
| 10a | 节点物理环境运行时：NodeEnvService + EnvPlugin + 环境可视化 | nodeenv |
| 10b | FreeMarker 环境指令 + `cmpp_dynamicconfig` 迁移台账 | migration/publish、nodeenv |
| 10c | 节点动态数据源 master/slave 适配层（配置/状态/连接池指标） | node-datasource |
| 10d | Solr 物理适配（REST、默认关闭优雅降级）+ 独立服务切换/下线部署包与手册 | deploy/solr、docs/阶段10d |
| 10e | 节点运行时门户迁移：旧 sysMenu/runtimeConfig 双源迁移器 + 更新日志 changelog 双态闭环 | migration/node-portal |
| 阶段11 | 交付前总验收：干净构建、71 项全模块只读巡检、部署静态校验、本总览与验收报告 | smoke_stage11、docs/阶段11 |
| 阶段12 | 老系统全量功能比对与遗漏核查：20 业务域、51 旧 Action→38 Controller、179 FTL 页面覆盖、11 独立服务决策矩阵、P0/P1/P2 遗漏分级 | docs/阶段12 |
| 阶段13a | 旧 authority 权限模型方法级研读 + `migration/authority` 只读导出/幂等导入 + 用户组权限规则 | docs/阶段13a、migration/authority |
| 阶段13b | 旧 XList 列表视图配置驱动迁移：`form_list_config` 版本快照、三数据源取数、运行时渲染 + `migration/xlist` | docs/阶段13b、migration/xlist |
| 阶段14a | 开放接口 HMAC 签名鉴权、应用凭证（AppKey/Secret）与字段适配器 | docs/阶段14a |
| 阶段14b | DataProvider 兼容入口与 Proxy 安全重建（服务端代理白名单/超时） | docs/阶段14b |
| 阶段14c | 工作流实例级运维（三态/挂起/终止/审计时间线）与运行时节点补全 | docs/阶段14c |
| 阶段14d | 工作流插件运行时与 switch 条件迁移、插件执行时间线联动 | docs/阶段14d |
| 阶段14e | 工作流节点级数据隔离 + 实例详情插件执行时间线联动 | docs/阶段14e |
| 阶段14f | 工作流设计时节点隔离 + 运维端点资源级校验（off 19/on 24 双模式冒烟） | docs/阶段14f |
| 阶段14g | 节点切换器后端会话联动与前端对接（切换即刷新节点上下文） | docs/阶段14g |
| 阶段14h | 流程实例分页节点过滤 SQL 下推 + 运行时门户补测 | docs/阶段14h |
| 阶段14i | 增强待办节点隔离与任务操作纵深校验（办理人/候选组/越权） | docs/阶段14i |
| 阶段15 | 节点入口与运行时菜单对齐老系统：节点配置驱动运行时菜单 | docs/阶段15 |
| 阶段16 | 根节点管理页功能对齐老系统：节点卡片、设计时/运行时双入口、使用人数 | docs/阶段16 |
| 阶段17 | 运行时菜单动态驱动 + 固定功能分区（底部系统功能，不随节点菜单变化） | docs/阶段17 |
| 阶段18 | 老系统全量操作链深度比对与主动补齐 + 运行时资源中心（文件夹树/面包屑/在线编辑） | docs/阶段18 |
| 阶段18b | 运行时脚本执行日志前台（列表/详情/执行结果与异常留痕） | docs/阶段18b |

> 完整逐阶段冒烟记录与阶段报告见主项目目录 `冒烟截图-20261216/`（原始截图 190 张；含本地绝对路径的冒烟 md/py/json 未入库）；脱敏后的 **179 张开发过程截图已入库 [`docs/screenshots/`](docs/screenshots/README.md)**（剔除含真实人员姓名 / 手机 / 邮箱的用户、成员、日志页共 11 张），各阶段交付 zip 见主项目目录 `CMPP全新重构工程-阶段*.zip`。

---

## 七、与旧 CMPP 系统的业务映射

| 旧系统（fmdb） | 新系统（cmpp_new） | 重构策略 |
|---|---|---|
| `cmpp_user` / `cmpp_role` / `cmpp_menu` / `cmpp_node` | `sys_user` / `sys_role` / `sys_menu` / `sys_node` 及关联表 | RBAC 重写，旧密码哈希兼容校验后升级 BCrypt |
| 节点 `Node.nosqlHost` / `getRuntimeUrl()=.../CmppRT/` | 节点物理环境 + `node-env`（NoSQL/CmppRT 远程拓扑预留，见已知边界） | 先对齐语义，物理服务在预发/生产窗口接入 |
| 设计时 DevelopMgrAction / 运行时 RuntimeMgrAction | 后台 `/system/*` 设计时 + `/runtime/*`、`/portal/home` 运行时 | 双态同源，节点门户配置驱动 |
| `cmpp_form` / `cmpp_formfield` / `cmpp_viewconfig` / `cmpp_listconfig` | `form_def.config_json`（设计器配置聚合） | 表单定义与字段配置 JSON 化，保留 `formCode` 映射 |
| 503 张 `frm_*` 可视化动态表 | `form_data`（`form_id` + `data_json`） | JSON 混合存储，迁移时按 `formId` 归集 ETL |
| `cmpp_content` / 文章/推荐位 | `content` | 统一内容主表 + 扩展 JSON，状态机对齐 |
| `cmpp_template` / 四套动态发布 | `template_def` + 发布器插件化 + FreeMarker 运行时渲染 | 模板与发布渠道解耦 |
| `Cmpp_Image` 图片处理 / `cmpp_resource` | `resource_file` + 存储抽象（MinIO/OSS/CDN 预留） | 上传/目录/统计先行，缩略图水印后续 |
| `cmpp_workflow` / 工作流实例 | Flowable `wf_*` 表 + BPMN 引擎 + 旧实例语义迁移 | 候选/会签/委派/转办/归档对齐 |
| `cmpp_script` Rhino 脚本沙箱 | `script_def` + Rhino 沙箱 + 内置插件 + 版本 | 安全沙箱 + 白名单，默认禁用任意脚本 |
| `cmpp_solrcloud` 检索 | 本地索引引擎（默认）+ Solr REST 适配（可选 profile） | core 命名忠实旧规则，未启用优雅降级 |
| `cmpp_dynamicconfig` / `cmpp_dynamic2config` | 节点环境台账 + FreeMarker env 指令 | 只读导出 + 幂等导入 |
| `cmppdb` KV 配置 | Redis + `sys_config` | 配置中心化 |
| 旧 sysMenu / runtimeConfig / welcomeUrl / topBar | `node_portal_config` + 运行时门户菜单/更新日志 | 双源迁移器（DB 兜底 + 脚本文件仓库），源空如实统计 |

> 完整字段级映射见主项目目录 `CMPP真实库盘点与字段级迁移映射报告.md` 与 `数据库盘点/migration-mapping.yml`（38 张 `cmpp_*` 系统表映射 + `frm_*` 通用 ETL + 枚举/校验/批次）。

---

## 八、旧数据迁移（12 个域迁移器）

旧生产库为 MySQL 5.7（`fmdb`，541 表 / 约 54.8GB，其中 38 张 `cmpp_*` 系统表、503 张 `frm_*` 动态表）。迁移遵循：**只读盘点 → 导出（export）→ 幂等导入（import，默认 dry-run，`--commit` 落库）→ 行数/抽样/校验和比对 → 双跑灰度 → 旧库只读快照可回切**。

`migration/` 下 14 个域：`form`、`user`、`usergroup`、`workflow`、`script`、`publish`、`resource`、`schedule`、`subscription`、`openapi`、`node-message`、`node-portal`、`authority`、`xlist`。每个域含 `export_*.py`（旧库只读导出）、`import_*.py`（登录新系统后幂等 upsert）与 `README.md`。

- 旧生产库连接为**只读账号**，仅允许 SELECT/SHOW/information_schema/`mysqldump --no-data`，禁止写与 DDL。
- 密码策略：旧 `cmpp_user.password` 旧哈希**兼容校验通过后立即升级 BCrypt**，不强制重置；旧用户默认无功能角色与 `sys_user_node` 授权，需在迁移后按节点补授权（见已知边界）。
- 节点门户迁移器对旧 `sysMenu` 顶层/accordion 菜单做保守扁平化，旧 jhtml URL 保守回退 `/runtime/home` 并保留 `legacyUrl/remark`，不臆造源数据；旧门户真实数据若在旧服务器文件仓库/Mongo，可用 `--script-dir` 或后续 Mongo 源补采。

---

## 九、部署与独立服务下线

- 一键部署：`bash deploy/install.sh [--with-solr]`，自动检查工具链、构建前后端、生成 `.env`、`docker compose up -d`、等待健康检查。
- 编排：`deploy/docker-compose.yml`（mysql/redis/minio/admin/nginx；Solr 为 `--profile solr` 可选服务），`deploy/nginx/conf.d/cmpp.conf` 负责 SPA 回退与 `/api`、`/upload` 反代，`solr.conf.example` 为可选反代示例。
- 独立服务切换/下线：旧 `solrcloud / dynetty / dynweb_fm / DynPlus / Cmpp_Image / varnish / mailer / reportdata / loadbalance` 的通用六步下线（盘点 → 适配 → 灰度 → 切流 → 观察 → 下线回滚）见 `docs/阶段10d-独立服务切换与下线手册.md`。
  - **mailer（SMTP 外发）与 reportdata（报表口径）建议暂不下线**；
  - 旧进程真实停止、流量灰度与回滚需在预发/生产窗口执行，本地交付的是适配代码、部署包与操作手册。

---

## 十、验收与质量

- **干净构建**：后端 `mvn clean package -DskipTests` BUILD SUCCESS（约 29s，产出 `cmpp-admin/target/cmpp-admin.jar`）；前端 `pnpm build` 通过。
- **冒烟回归**：`冒烟截图-20261216/` 下 24 个 `smoke_*_result.json` 合计 **665/665 全部通过**；阶段11 新增 `smoke_stage11_delivery_audit.py` 对 24 个业务域 71 个只读端点巡检全绿，并含错误口令（10004）、未登录（401/10001）负例。
- **部署静态校验**：`docker compose config -q`（默认与 `--profile solr`）、`bash -n install.sh`、`bash -n deploy/solr/init-solr.sh` 均通过。
- **浏览器截图**：脱敏后 179 张开发过程截图存于 [`docs/screenshots/`](docs/screenshots/README.md)（原始 190 张保留在开发机 `冒烟截图-20261216/`），覆盖设计时与运行时关键页面；提交前已剔除含真实个人信息的 11 张用户 / 成员 / 日志截图。
- **接口文档**：运行时 `/doc.html`（Knife4j/OpenAPI3）；`docs/接口说明.md` 为阶段1 核心 API 的可复制 Markdown 说明（后续阶段接口以在线 OpenAPI 与各阶段报告为准）。

---

## 十一、已知边界与上线前待办（诚实声明）

以下为本地环境无法完整闭环、需在预发/生产窗口或真实旧数据到位后完成的事项，**不谎称已完成**：

1. **#40 旧独立服务真实下线（进行中）**：dynetty/dynweb_fm/DynPlus/Cmpp_Image/varnish/mailer/reportdata 等旧进程的真实停止、流量灰度切换与回滚需生产/预发窗口；本地已交付适配代码、compose profile、nginx 示例与六步下线手册。
2. **#49 物理拓扑远程验证（进行中）**：旧 `Node.nosqlHost`（NoSQL）与 `getRuntimeUrl()=.../CmppRT/`（远程节点运行时）本地无独立归档/运行实例，需在预发/生产做 `NodeEnv.refresh` 远程热更新验证；未凭空造 NoSQL/CmppRT 服务。
3. **Solr 适配**：未 1:1 复刻旧 V3 分组/游标/stats/自动建 collection，不自动建 core，本地未实拉 Solr 容器；core 命名与 edismax 检索/增删/健康已对齐，未启用时优雅降级。
4. **旧门户真实源**：旧 sysMenu/runtimeConfig/welcomeUrl/topBar 真实数据在旧服务器 `script_dir` 文件仓库或 Mongo，本地归档未留存；迁移器已支持 DB 兜底与 `--script-dir` 文件源，Mongo 源与旧 jhtml URL 业务二次绑定待补。
5. **权限与数据口径**：旧用户默认无功能角色与 `sys_user_node` 授权，迁移后需补授权；`data_scope` 仅三域试点，`scope=2` 开启前需清洗 `node_id` 口径；dashboard 卡片/快捷入口尚未按权限完全收敛。
6. **会话与缓存**：Sa-Token 本地内存 DAO 重启需重登，生产切 Redis 持久会话；阶段8 单体本地 TTL 缓存，Redis 多级缓存随 #40 评估。
7. **历史遗留**：9b-2 分块续传 PauseResumeUploadAction、SendFilePlugin CDN 回推/删除覆盖/域名白名单、远程文本拉取回写归后续；9b-4 连续失败计数为内存态、旧订阅脚本正文导入留空；阶段7 内置插件为 7 个只读 db/env、调试无断点单步；模板版本回滚采用「复制为新版本」；旧 `cmpp_script` 44 条仅元数据、dynPage 数据池脚本源码待补录；v1 大量 Android `.html` 接口 URL 默认草稿待业务绑定模板选择性发布。
8. **临时数据清理**：冒烟临时节点与 `node_portal_config` 已清理；历史 `SMOKE10A/SMOKE10C` 约 9 行 `node_code LIKE 'SMOKE%'` 的 portal_config 残留待用户确认后统一清理（不擅自删除用户数据）。
9. **安全**：旧生产库口令曾在盘点中明文出现，建议轮换；生产部署必须更换 `deploy/.env` 全部默认口令、启用 HTTPS、限制 `/doc.html` 与 actuator 暴露面、定期备份 MySQL 与上传目录。

---

## 十二、文档索引

- [`CHANGELOG.md`](CHANGELOG.md)：阶段 1–18b 变更摘要（正式 Release 前按开发阶段汇总）。
- [`LICENSE`](LICENSE)：MIT 开源协议（Copyright © 2026 李昌雪 licx）。
- `docs/接口说明.md`：阶段1 核心 API（统一响应、错误码、请求/响应示例，可直接复制到语雀）。
- [`docs/screenshots/README.md`](docs/screenshots/README.md)：开发过程截图索引（179 张，含精选预览、完整编号索引与脱敏说明）。
- `docs/阶段9b-6-节点与设计时运行时双态-忠实迁移方案.md`：节点隔离与双态迁移的忠实还原方案。
- `docs/阶段10d-独立服务切换与下线手册.md`：旧独立服务六步切换/下线/回滚手册。
- `docs/阶段11-交付验收报告.md`：阶段11 干净构建、巡检、部署校验、冒烟汇总与上线 checklist。
- [`docs/阶段12-老系统全量功能比对与遗漏核查报告.md`](docs/阶段12-老系统全量功能比对与遗漏核查报告.md)：20 业务域 / 51 Action→38 Controller / 179 FTL 覆盖 / 11 独立服务决策与 P0–P2 遗漏分级。
- [`docs/阶段13a-旧权限路径迁移与组权限规则.md`](docs/阶段13a-旧权限路径迁移与组权限规则.md)：旧 authority 方法级迁移、用户组权限规则。
- [`docs/阶段13b-XList配置驱动与运行时渲染.md`](docs/阶段13b-XList配置驱动与运行时渲染.md)：XList 列表视图配置模型、版本快照与运行时渲染。
- [`docs/阶段14a-开放接口签名鉴权与字段适配器.md`](docs/阶段14a-开放接口签名鉴权与字段适配器.md)：HMAC 签名、AppKey/Secret、字段适配器。
- [`docs/阶段14b-DataProvider兼容与Proxy安全重建.md`](docs/阶段14b-DataProvider兼容与Proxy安全重建.md)：DataProvider 兼容入口与服务端代理安全。
- [`docs/阶段14c-工作流实例级运维.md`](docs/阶段14c-工作流实例级运维.md)：实例三态运维与审计时间线。
- [`docs/阶段14d-工作流插件运行时与switch条件迁移.md`](docs/阶段14d-工作流插件运行时与switch条件迁移.md)：插件运行时与 switch 条件。
- [`docs/阶段14e-工作流节点级数据隔离与插件时间线联动.md`](docs/阶段14e-工作流节点级数据隔离与插件时间线联动.md)：节点级隔离与插件时间线。
- [`docs/阶段14f-工作流设计时节点隔离与运维资源校验.md`](docs/阶段14f-工作流设计时节点隔离与运维资源校验.md)：设计时隔离与资源级 IDOR 兜底。
- [`docs/阶段14g-节点切换器会话联动与前后端一致性.md`](docs/阶段14g-节点切换器会话联动与前后端一致性.md)：切换器会话联动。
- [`docs/阶段14h-流程实例分页SQL下推与运行时门户补测.md`](docs/阶段14h-流程实例分页SQL下推与运行时门户补测.md)：节点过滤 SQL 下推。
- [`docs/阶段14i-增强待办节点隔离与任务操作纵深校验.md`](docs/阶段14i-增强待办节点隔离与任务操作纵深校验.md)：增强待办与任务纵深校验。
- [`docs/阶段15-节点入口对齐与运行时菜单配置驱动.md`](docs/阶段15-节点入口对齐与运行时菜单配置驱动.md)：节点入口与配置驱动菜单。
- [`docs/阶段16-根节点管理页功能对齐老系统.md`](docs/阶段16-根节点管理页功能对齐老系统.md)：根节点管理工作台对齐。
- [`docs/阶段17-运行时菜单动态驱动与固定功能归位.md`](docs/阶段17-运行时菜单动态驱动与固定功能归位.md)：动态菜单与底部固定分区。
- [`docs/阶段18-老系统全量操作链主动审计与补齐路线.md`](docs/阶段18-老系统全量操作链主动审计与补齐路线.md)：全量操作链审计与补齐路线。
- [`docs/阶段18b-运行时脚本执行日志前台.md`](docs/阶段18b-运行时脚本执行日志前台.md)：脚本执行日志前台。
- 主项目目录 `冒烟截图-20261216/冒烟记录-阶段*.md`：逐阶段冒烟记录与浏览器截图。
- 主项目目录 `CMPP系统详细说明书.md`、`CMPP全新重构总体方案.md`、`CMPP真实库盘点与字段级迁移映射报告.md`：旧系统还原、总体方案与库盘点。

---

## 十三、本地开发约定

- 后端代码统一中文注释，标注开发者 `licx` 与年份 `2026`；统一响应 `Result<T>`，`code=0` 为成功（FORBIDDEN=10003、LOGIN_FAILED=10004、PARAM_ERROR=90001、ERROR=99999、未登录 HTTP401/code=10001）。
- 雪花 ID 经 Jackson 序列化为字符串，避免前端 JS 精度丢失；前端所有 id 按 `string | number` 处理。
- 前端采用科技磨砂玻璃主题（深色渐变登录页、玻璃卡片、深色侧边栏），拒绝简陋示例风格。
- 提交前请保证：后端 `mvn -DskipTests clean package` 通过、前端 `pnpm build` 通过；新增只读巡检可复用 `冒烟截图-20261216/smoke_stage11_delivery_audit.py`。
