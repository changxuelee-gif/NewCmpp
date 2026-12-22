# 阶段10e · 节点运行时门户配置迁移器（旧 sysMenu / runtimeConfig → node_portal_config）

开发者：licx 2026-12。本迁移器服务于 **#44 节点多租户隔离与设计时/运行时双态闭环**，并与阶段10d《独立服务切换与下线手册》衔接：旧运行时独立前端（`cmpp_dynetty` / `dynweb_fm`）下线后，由新平台 `PortalLayout`（`/runtime/*`）承接节点运行时门户，本迁移器负责把旧节点菜单与运行时配置搬到新库 `node_portal_config`。

## 1. 旧系统实证（2026-12 只读核查，不凭记忆）

- 旧 `RuntimeMgrAction` / `DevelopMgrAction` 通过 `ScriptService.open(nodeId, ScriptType.sysMenu|runtimeConfig, nodeId+"")` 读取节点级运行时菜单/配置，保存走 `ScriptService.save(...)`。
- `ScriptService` 物理存储有两种模式：
  1. **文件模式（默认）**：`{script_dir}/{nodeId}/{sysMenu|runtimeConfig}/{bizId}/` 下版本化文件，文件名形如 `{ids}_{时间戳}_{user}_{release|debug}`；旧 `getLatestScript(stateType=5)` 优先 release、取最新。
  2. **MongoDB 模式（可选）**：`mongoDBClientService.getState()==1` 时存 Mongo（本迁移器暂未实现 Mongo 源，见第 6 节边界）。
- 旧生产库 `fmdb.cmpp_script` 表实测仅 44 行 `common.*` 公共函数元数据（列 `id,name,nodeid,creator,createdate,intro`，**无 type/bizid 列**），不含 sysMenu/runtimeConfig/welcomeUrl/topBar 数据；因此 **DB 源仅作兜底，主源是旧服务器脚本文件仓库**。
- 旧结构：
  - sysMenu（`SysMenuPlugin` 实证）：`{"topBar":{"buttons":[{text,url,comment,blank}]},"accordion":[{"title,comment,buttons":[...]}]}`。
  - runtimeConfig（`RuntimeMgrAction` 实证）：`{"welcomeUrl","headInject","bodyInject","changelogInject"}`，其中 `changelogInject` 是嵌套 JSON 字符串 `{"changelog":[{"changeDate","changeDetail":[{"title",...}]}]}`。

## 2. 文件清单

| 文件 | 作用 |
| --- | --- |
| `export_legacy_node_portal.py` | 只读导出：旧库 `cmpp_script` 兜底扫描 + 旧脚本文件仓库 `--script-dir` 扫描，输出 `output/legacy_node_portal_export_<ts>.json`（含 items/stats） |
| `import_node_portal.py` | 幂等导入：登录本地后端 → 节点 oldId/nodeCode 映射 → 菜单结构映射 → `PUT /system/node-portal` upsert；默认 dry-run，`--commit` 写入 |
| `output/` | 导出 JSON 与导入结果 JSON（运行后生成） |

## 3. 快速使用

```bash
cd cmpp-new/migration/node-portal

# 1) 导出（主源：旧服务器脚本文件仓库；DB 源默认一并兜底，--no-db 可跳过）
python3 export_legacy_node_portal.py --script-dir /data/cmpp_script
# 或用环境变量：export CMPP_LEGACY_SCRIPT_DIR=/data/cmpp_script && python3 export_legacy_node_portal.py

# 2) 预演导入（默认 dry-run，只打印计划，不写库）
python3 import_node_portal.py output/legacy_node_portal_export_<ts>.json

# 3) 确认计划后幂等写入（PUT 按 nodeId upsert，可重复执行）
python3 import_node_portal.py output/legacy_node_portal_export_<ts>.json --commit
```

导入结果写入 `output/import_node_portal_result_<ts>.json`，含每个旧节点的 insert/update/skip、菜单数、字段非空标记与错误。

## 4. 映射规则

### 4.1 旧 sysMenu → 新 `menu_json`（PortalMenu 数组）

- `topBar.buttons` 与 `accordion[].buttons` 扁平化展开为菜单项；`accordion.title` 记入 `remark` 保留分组来源。
- 新菜单字段：`key`（稳定 `legacy-N`，同源同序幂等）、`title`、`icon=Menu`、`path`。
- URL 保守映射（避免离线无法解析的旧 jhtml 死链）：
  - `http(s)://` 外链原样保留（运行时新标签打开）；
  - 含 search/message/todo/workflow/template/page/form 等关键词 → 映射到 `/runtime/search|message|todo|page|form`；
  - 其余旧内部 `*.jhtml` → `path=/runtime/home` 回退，**原始 URL 保留在 `legacyUrl` 与 `remark`**，供业务二次绑定；
  - 空 URL → `/runtime/home`。

### 4.2 旧 runtimeConfig → `node_portal_config`

| 旧字段 | 新列 | 处理 |
| --- | --- | --- |
| `welcomeUrl` | `welcome_url` | 直映（外链/`/runtime` 内页） |
| `headInject` | `head_inject` | 直映（运行时注入 `<head>`） |
| `bodyInject` | `body_inject` | 直映（运行时注入主体） |
| `changelogInject`（嵌套 JSON 字符串/对象） | `changelog_json` | 解析后规范化为 JSON 字符串；非法 JSON 原样保留并在导入结果告警 |
| —（sysMenu 映射结果） | `menu_json` | 见 4.1 |
| — | `status=0`、`remark` | 标记"阶段10e 旧门户配置迁移" |

## 5. 幂等、回滚与安全

- **幂等**：后端 `NodePortalConfigServiceImpl.saveByNode` 按 `node_id` 查存在则 update、否则 insert；导入脚本重复 `--commit` 不会产生重复行，菜单 key 由源确定性生成。
- **默认安全**：导入默认 dry-run，必须显式 `--commit`；导出对旧生产库仅 SELECT，文件源只读。
- **回滚**：导入前可先在设计时"节点管理 → 门户配置"导出/截图原 `menu_json` 等字段；回滚时对目标节点重新 PUT 原 JSON，或按 `node_id` 删除 `node_portal_config` 行后由 `NodeInitService` 重建默认配置（仅影响门户配置，不影响节点主数据）。

## 6. 诚实边界

1. **本地归档与只读 RDS 未留存节点级 sysMenu/runtimeConfig 真实数据**：旧生产 `cmpp_script` 仅公共脚本元数据，真实配置在旧服务器 `script_dir` 文件仓库或可选 MongoDB；本迁移器已就绪但需运维提供 `--script-dir`（或 Mongo 导出）后才能搬运真实菜单。本地冒烟用构造 fixture 验证映射/幂等/写入链路。
2. **MongoDB 源未实现**：若旧节点启用了 Mongo 脚本存储，需先从旧 Mongo 导出 `{nodeId,type,bizId,content}` 为 JSON，再走本脚本文件/DB 兼容格式或扩展 `scan_mongo_source`。
3. **旧内部 jhtml URL 需业务二次绑定**：`xform!list.jhtml?formId=...` 等依赖旧表单/内容雪花 ID 映射，离线无法可靠转换，当前回退门户首页并保留原 URL，不臆造新路由。
4. **changelog 展示为轻量时间线**：新运行时工作台 `portal/home.vue` 解析 `changelog_json.changelog[]` 展示日期与标题；旧 `changeDetail` 中的图片/富文本未做完整渲染，需要时再扩展。
5. 迁移器不替代阶段10d 的旧运行时服务下线流程；旧 `dynetty/dynweb_fm` 进程仍需按《阶段10d 独立服务切换与下线手册》灰度切流后下线。
