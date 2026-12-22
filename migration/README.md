# 旧 CMPP 系统数据迁移工具集（migration）

> 开发者：licx（李昌雪） · 2026-12
> 用途：把旧版 CMPP（`fmdb` 库）各业务域的**只读盘点 / 导出**为 JSON/JSONL，再导入全新重构平台（NewCmpp）。
> 本目录脚本是**一次性迁移工具**，不是线上运行时组件；后端正式迁移能力见 `cmpp-business` 模块与根 README 第八节。

---

## 一、安全红线（务必先读）

1. **旧生产库只读**：所有 `export_legacy_*.py` 仅允许 `SELECT` / `SHOW` / `information_schema` 查询，禁止 `INSERT/UPDATE/DELETE` 与任何 DDL；禁止对旧库执行写操作。
2. **凭据不入库**：仓库内**不含**真实旧生产主机、账号、口令。脚本顶部连接配置已统一脱敏为占位符（`rm-<LEGACY_RDS_HOST>`、`<LEGACY_DB_USER>`、`CHANGE_ME_LEGACY_DB_PASSWORD`）。运行时请通过**环境变量 / CLI 参数 / 本地编辑顶部配置**传入，切勿把真实口令提交回仓库。
3. **导出数据不入库**：各域 `output/` 目录存放真实导出结果（含用户、用户组、工作流、动态页面、素材、权限等业务与个人数据），已被根 `.gitignore` 的 `migration/**/output/` 规则排除，**不会提交到 Git**。请勿手动 `git add -f` 强制加入，也不要把 `output/` 外传。
4. **导入目标为本地新平台**：`import_*.py` 默认指向 `http://127.0.0.1:8080/api/v1`，演示账号 `admin / Admin@123` 仅用于本地冒烟；生产导入前必须更换管理员口令并按环境隔离。
5. 旧库只读账号口令曾在历史脚本中明文出现，**迁移完成后应在旧库侧轮换 / 回收该只读账号**。

---

## 二、环境准备

```bash
python3 -m pip install pymysql requests
```

- 导出侧依赖 `pymysql`（连旧 MySQL 5.7/8.0）。
- 导入侧依赖 `requests`（调用新平台 `/api/v1` 接口）。
- 部分脚本（如 `authority/export_legacy_authorities.py`）已支持 `CMPP_LEGACY_DB_HOST / CMPP_LEGACY_DB_USER / CMPP_LEGACY_DB_PASSWORD / CMPP_LEGACY_DB_NAME` 环境变量；其余脚本请按文件头注释通过 CLI 参数或编辑顶部 `DB` 字典传入连接信息。

```bash
# 示例：旧库只读导出（凭据走环境变量，不写进命令历史之外的文件）
export CMPP_LEGACY_DB_HOST='rm-xxxx.mysql.rds.aliyuncs.com'
export CMPP_LEGACY_DB_USER='readonly_user'
export CMPP_LEGACY_DB_PASSWORD='请替换为只读口令'
export CMPP_LEGACY_DB_NAME='fmdb'

python3 migration/user/export_legacy_users.py
# 产物：migration/user/output/legacy_users_<时间戳>.json
```

```bash
# 示例：导入到本地新平台（先启动后端 8080 与前端 5173）
python3 migration/user/import_users.py \
  --file migration/user/output/legacy_users_<时间戳>.json \
  --api-base http://127.0.0.1:8080/api/v1 \
  --login admin --password Admin@123
```

> 各脚本的精确参数以 `python3 <script>.py --help` 与文件头 docstring 为准；不同历史版本旧表列名可能缺失，导出脚本对缺失列以 `NULL` 占位兼容。

---

## 三、业务域与脚本清单（12 个域）

| 业务域 | 目录 | 旧库导出（只读） | 新平台导入 |
| --- | --- | --- | --- |
| 用户 | `user/` | `export_legacy_users.py` | `import_users.py` |
| 用户组 / 角色 | `usergroup/` | `export_legacy_user_groups.py` | `import_user_groups.py` |
| 权限 | `authority/` | `export_legacy_authorities.py` | `import_authorities.py` |
| 可视化表单 | `form/` | `export_legacy_forms.py`、`inventory_frm_tables.py` | `import_legacy_forms.py`、`migrate_frm_data.py` |
| 工作流 | `workflow/` | `export_legacy_wf.py` | `import_legacy_wf.py`、`migrate_workflow.py` |
| 动态发布（配置/页面/统计） | `publish/` | `export_legacy_dynamic_config.py`、`export_legacy_dynamic_pages.py`、`export_legacy_dynamic_r.py` | `import_legacy_dynamic_pages.py`、`seed_demo_stage8.py` |
| 节点门户 | `node-portal/` | `export_legacy_node_portal.py` | `import_node_portal.py` |
| 节点消息 | `node-message/` | `export_legacy_node_message.py` | `import_node_message.py` |
| 开放接口 | `openapi/` | `export_legacy_interface.py` | `import_open_interface.py` |
| 脚本 / 脚本日志 | `script/` | `export_legacy_scripts.py` | `import_legacy_scripts.py` |
| 定时任务 / 监控 | `schedule/` | `export_legacy_monitor.py` | `import_monitor.py` |
| 素材资源 | `resource/` | `export_legacy_resource.py` | `import_resource.py` |
| 订阅回放 | `subscription/` | `export_legacy_subscription.py` | `import_subscription.py` |
| 列表（xlist） | `xlist/` | `export_legacy_xlist.py` | `import_xlist.py` |

> 说明：上表按业务域归并，实际共 34 个 Python 脚本；`form/`、`workflow/`、`publish/` 因涉及表结构盘点、BPMN 转换与演示种子，脚本数量更多。

---

## 四、标准迁移流程

1. **盘点**：先跑各域 `inventory_*` / `export_*`，确认旧表、字段、数据量与脏数据，产物落 `output/`（本地保留，不入库）。
2. **导出**：只读导出为 JSON / JSONL，核对条数与关键字段（用户、节点、表单、流程、发布页）。
3. **清洗映射**：按新平台字段模型做 ID 映射（旧 `id` → 新 `oldId`）、节点归属、租户/节点隔离、密码哈希策略转换。
4. **导入**：先导入基础主数据（用户、用户组、权限、节点），再导入依赖数据（表单、工作流、发布、素材、订阅），最后导入运行时数据（消息、脚本日志、监控）。
5. **校验**：导入后在新平台前端逐域冒烟（列表条数、详情、设计时/运行时双态、节点隔离），并与导出 JSON 抽样比对。
6. **下线旧服务**：核对无误后按根 README 第九节「部署与独立服务下线」切换流量并下线旧 CMPP 独立服务。

---

## 五、常见问题

- **连接超时 / 拒绝**：确认本机可访问旧 RDS 白名单、VPN/内网；`connect_timeout` 已在脚本顶部设置。
- **字段缺失报错**：旧库历史版本表结构差异，导出脚本对缺失列以 `NULL` 占位；如遇未覆盖字段，按 `WANTED_COLUMNS` 列表补充映射。
- **`output/` 没出现在 Git**：这是预期行为（`.gitignore` 排除）；迁移产物只保存在本地磁盘，不随仓库分发。
- **导入 401/403**：先确认新平台后端已启动、`admin/Admin@123` 可登录，且导入账号具备对应节点的数据权限。
