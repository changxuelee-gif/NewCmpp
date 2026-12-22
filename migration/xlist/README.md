# 阶段13b XList 列表视图配置迁移器

> 开发者: licx 2026-12 全新重构
> 保真旧系统 `cmpp_listConfig`（旧设计时 `develop/xlist/listManage_*.ftl` + 运行时 `runtime/xlist`）。

## 1. 旧系统对应关系

| 旧系统 | 新系统 | 说明 |
| --- | --- | --- |
| `cmpp_listConfig(listId, formId, name, config)` | `form_list_config(id, node_id, form_id, legacy_list_id, list_name, source_type, config_json, version)` | 旧表无 nodeId，新系统显式补 `node_id` 做节点（类租户）隔离 |
| `VersionHelper2` 版本 key=`nodeId_formId_listId_list` | `form_list_config_version` | 每次保存写快照，支持历史回滚 |
| `ListConfigAction.saveListConfig` | `POST /api/v1/form-list-configs` / `PUT` | 新增返回 id；更新 version+1 并写版本 |
| `copyListConfig` | `POST /{id}/copy` | 复制为 `_copy` |
| `delListConfig` | `DELETE /{id}` | 逻辑删主表，版本留档 |
| `XListAction.data`（default/sql/url/service/bak） | `POST /{id}/data` | default 走 `form_data.data_json`；sql 只读 SELECT；url 服务端拉取 |
| `XListAction.render` 配置下发 | `GET /{id}/runtime-config` | 复刻旧 `ListConfig.getConfig()` 清洗 |
| `xlist_noauth`（登录免业务权限） | `POST /public/{id}/data`、`GET /public/{id}/runtime-config` | 全局登录拦截仍生效，不挂 `@SaCheckPermission` |
| `XListAction.runScript/serverScript` | `POST /{id}/run-script` + `config.serverInject` | Rhino 原地二次处理 data |

## 2. 导出（旧库只读）

```bash
cd cmpp-new/migration/xlist
pip3 install pymysql
python3 export_legacy_xlist.py \
  --host rm-xxxx.mysql.rds.aliyuncs.com --port 3306 \
  --user <LEGACY_DB_USER> --password '只读口令' --database cmpp \
  --out output/legacy_xlist.jsonl
```

仅执行 `SELECT listId,formId,name,config FROM cmpp_listConfig`，不写旧库。

## 3. 导入（新库幂等）

```bash
# 1) 先校验（不写库）
python3 import_xlist.py --input output/legacy_xlist.jsonl --verify \
  --host 127.0.0.1 --user root --password 'Cmpp@2026' --database cmpp_new \
  --form-id-map '{"101":"2133218855958687745"}' \
  --node-id 2133218849516236802

# 2) 正式导入（重复执行按 node_id+legacy_list_id 更新，不产生重复）
python3 import_xlist.py --input output/legacy_xlist.jsonl \
  --host 127.0.0.1 --user root --password 'Cmpp@2026' --database cmpp_new \
  --form-id-map '{"101":"2133218855958687745"}' \
  --node-id 2133218849516236802
```

### 表单与节点映射规则（保守，不编造）

1. `formId` 优先取 `--form-id-map`；否则按 `form_def.form_code = 旧 formId AND source='legacy'` 匹配。
2. `node_id` 优先 `--node-id`；否则取映射到的 `form_def.node_id`；仍无法确定则跳过并计入 `skipped`。
3. `source_type` 从 `configJson.sourceType` 解析，非法/缺失回落 `default`。
4. 幂等键 `(node_id, legacy_list_id)`：存在则 UPDATE，否则 INSERT。

## 4. 迁移后核对

- 设计时：`/develop/xlist` 列表页可看到导入配置，点"设计"回显 columns/search/buttons/注入。
- 运行时：`/runtime/xlist?listId=<新id>` 验证 default/sql/url 取数与分页。
- 旧 `serverInject` 与按钮 `script` 随 `config_json` 原样保留；运行时脚本经 Rhino 执行，异常降级不阻断取数。
- 旧 `service`（搜索服务 SearchHelper）与 `bak`（分表备份 `_bak`）数据源依赖独立搜索服务/分表，属阶段10/#40 独立服务下线与物理分表范畴，本阶段不内置，配置保留待后续适配。

## 5. 边界与安全

- sql 数据源在新系统强制仅允许单条 `SELECT`，禁止写/DDL/多语句/`order by`/`limit`（由服务端统一注入排序分页），这是实现层加固，业务语义不变。
- url 数据源仅允许 `http/https`，服务端发起请求，需确保目标为可信内网/公网数据源。
- 导出文件可能含 SQL/脚本，按敏感配置文件保管，勿提交到公开仓库。
