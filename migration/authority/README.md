# 阶段13a · 旧 cmpp_authority 权限路径规则迁移器

> 开发者：licx（李昌雪） · 2026-12 全新重构
> 目标：把旧 CMPP「用户组 → 权限路径规则」的**数据级权限语义**平滑迁移到新系统，保真、可幂等重跑、可双跑校验。

## 1. 旧系统权限模型（方法级核对自 cmpp_web）

旧系统**没有独立角色表**，权限直接挂在用户组上：

```
cmpp_user(用户) ──cmpp_user_group──> cmpp_group(用户组) ──> cmpp_authority(权限路径规则)
```

`cmpp_authority` 字段：

| 字段 | 含义 |
|---|---|
| `id` | 旧规则主键（迁移幂等键 `legacy_id`） |
| `type` | **0=排除（拒绝优先）/ 1=授权（允许）** |
| `permission` | 位掩码：**1 查看 / 2 添加 / 4 修改 / 8 删除 / 16 发布** |
| `powerpath` | 权限校验正则，`SecurityManager` 用 `Pattern.matches` **全匹配** |
| `groupid` | 所属旧用户组 `cmpp_group.id` |
| `permissionString` | 中文权限项（查看,添加,修改,删除,发布） |

判定顺序（`com.ifeng.cmpp.security.SecurityManager#checkPermission`）：

1. `path` 为空 → **默认放行**；
2. 先取 `type=0` 排除规则，任一正则命中且操作位命中 → **拒绝**；
3. 再取 `type=1` 授权规则，任一命中 → **允许**；
4. 均未命中 → **默认拒绝**。

> 旧 `AuthorizationInterceptor` 仅做登录态 + `/system/` 系统权限（`Permission.MODIFY`）粗校验；
> 细粒度路径判定发生在业务代码调用 `SecurityManager.checkPermission(path, pType, data, formId, id)`，
> 路径模板支持 `${field}` 并可回查表单物理表（`formatPath`）。本阶段先保真**静态路径正则 + 操作位**，
> `${field}` 数据级回查随表单视图/XList（阶段13c）与数据权限（data_scope）后续增强。

## 2. 新系统承接方式（不破坏现有 RBAC）

新系统功能级权限走 **Sa-Token + `sys_role`/`sys_menu`(`perms`) + `@SaCheckPermission`**（32 个 Controller）。
本迁移器新增 **`sys_group_authority`** 表**原样保真**旧路径规则，二者并存、职责分离：

| 层 | 载体 | 管什么 |
|---|---|---|
| 功能级（新 RBAC） | `sys_role`/`sys_menu.perms` + 注解 | 能不能进入某个功能/接口（如 `system:group:add`） |
| 数据/路径级（旧语义保真） | `sys_group_authority` | 某用户组对某条业务路径/数据的 查/增/改/删/发布 操作位 |

- 后端 `SysGroupAuthorityService.evaluate` **复刻旧 SecurityManager 判定**（折叠连续斜杠、先排除后授权、默认拒绝、空路径放行），
  提供 `POST /api/v1/system/group-authorities/evaluate` 供**双跑比对**；
- 该求值器**默认不接入 Sa-Token 全局拦截**，避免改变现有 32 处注解鉴权行为（优化只在实现层，不瞎搞）；
  未来双跑稳定后，可在业务接口按需调用 `evaluate` 做数据级收口（开关与灰度留待后续阶段）。
- 前端在「系统管理 → 用户组 → 组权限」抽屉复刻旧 `group_permissions.ftl` 操作链：
  类型单选（授权/排除）、五个操作复选、正则表达式、权限中文自动回显、内置权限校验器。

## 3. 表结构（Flyway V19）

`sys_group_authority`：`id`(雪花)、`group_id`(新用户组)、`legacy_group_id`、`legacy_id`、
`auth_type`(0/1)、`permission`(位掩码)、`permission_string`、`powerpath`、
`source`(legacy/manual)、`batch_id` + 审计字段（create_by/time、update_by/time、deleted）。
索引：`group_id`、`legacy_id`、`legacy_group_id`（普通索引，逻辑删除后可重建，避免唯一索引冲突）。

## 4. 迁移步骤（只读旧库 → 幂等导入）

```bash
cd cmpp-new

# 0) 前置：后端已启动(8080)，admin/Admin@123 可登录；建议先迁用户组
python3 migration/usergroup/export_legacy_user_groups.py
python3 migration/usergroup/import_user_groups.py

# 1) 只读导出旧 cmpp_authority（仅 SELECT，红线）
python3 migration/authority/export_legacy_authorities.py
#    产物：migration/authority/output/legacy_authorities_<时间戳>.json

# 2) 幂等导入新库（按 legacy_id upsert，可反复重跑）
python3 migration/authority/import_authorities.py
#    可选 --verify：导入后按 legacyId 集合核对新库规则是否齐全
python3 migration/authority/import_authorities.py --verify
```

连接参数可用环境变量覆盖（默认沿用旧只读账号，**上线前必须轮换口令**）：

```bash
CMPP_LEGACY_DB_HOST=... CMPP_LEGACY_DB_USER=... CMPP_LEGACY_DB_PWD=... \
  python3 migration/authority/export_legacy_authorities.py
CMPP_API_BASE=http://127.0.0.1:8080/api/v1 CMPP_ADMIN_USER=admin CMPP_ADMIN_PWD=Admin@123 \
  python3 migration/authority/import_authorities.py
```

## 5. 幂等与映射规则

- **幂等键**：`legacy_id`（旧 `cmpp_authority.id`）；重跑为 update，不产生重复。
- **组映射**：优先导入体 `groupId`（新雪花）；否则 `legacyGroupId → sys_user_group.old_id`。
  映射不上计入 `groupMissing` 并跳过，**不自动建组**（避免脏数据）；先跑 usergroup 迁移后重跑本脚本即可补入。
- **字段兼容**：`authType` 兼容旧字段名 `type`；`permission` 位掩码经后端规范化（仅保留 1/2/4/8/16），
  `permissionString` 由后端按位重算，保证与旧 `permissionToString` 一致。
- **删除对齐**：新系统删除用户组时级联逻辑删除该组规则（对齐旧 `AuthorityAction.removeGroup` 删组同时删 authority）。

## 6. 双跑校验（迁移后核对）

1. 前端「用户组 → 组权限」抽屉核对规则条数、类型、操作位、正则；
2. 用抽屉内「权限校验器」输入旧请求路径 + 操作，比对旧系统 `SecurityManager` 结果；
3. `import_authorities.py --verify` 输出 `output/import_report_<时间戳>.json`，列出缺失 `legacyId`；
4. 抽样在旧库与新库分别对同一 `(用户组, path, action)` 求值，记录一致/差异，差异多为旧正则依赖
   `${field}` 数据回查或旧 URL 前缀差异，需在阶段13c/数据权限阶段补齐。

## 7. 边界与诚实声明

- 本阶段迁移的是**静态路径正则 + 操作位**规则；旧 `formatPath` 的 `${field}` 表单物理表回查、
  运行时动态数据级判定未在本阶段接入主链路，列入后续 data_scope / XList 阶段。
- 旧 `AuthorizationInterceptor` 的登录态粗校验已由 Sa-Token 全局登录拦截 + `@SaCheckPermission` 替代，
  不再迁移 Cookie `cmpp_token` MD5 校验（旧 `MD5(user+"Ifeng888")` 为弱令牌，现代等价为 Sa-Token 会话）。
- 旧 SSO/Google Authenticator/短信二次认证属 P1（阶段14+ 或按业务实际启用情况裁剪），不在本迁移器范围。
- 旧生产库只读红线不变：仅 `SELECT/SHOW/information_schema`，禁止写/DDL；口令曾明文出现，上线前轮换。
