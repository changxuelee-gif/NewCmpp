# CMPP 阶段10d - Solr 物理搜索部署说明（licx 2026-12）

本目录提供**可选的本地单机 Solr 9.6** 演示/预发部署，以及与新平台 `SolrSearchEngine`
（HTTP REST 适配，不依赖 SolrJ）配套的初始化脚本与字段清单。生产建议使用 **SolrCloud 集群**
（对齐旧 `cmpp_solrcloud` 的 `SearchService_V3` 语义）。

## 1. 一键启动本地单机 Solr（默认不启动）

```bash
# 在 cmpp-new 工程根目录
bash deploy/install.sh --with-solr
# 或仅启动 solr 服务（不重新构建）
docker compose -f deploy/docker-compose.yml --profile solr up -d solr
```

- Solr 控制台：http://localhost:8983/solr （单机模式，无鉴权，仅本机/内网演示）
- 数据卷：`cmpp-new_cmpp-solr-data`（容器内 `/var/solr`）
- 后端默认 `CMPP_SOLR_ENABLED=false`，即使 solr 容器启动，后端也不会写入；
  需在 `deploy/.env` 置 `CMPP_SOLR_ENABLED=true` 后 `docker compose -f deploy/docker-compose.yml up -d cmpp-admin`。

> 不启用 Solr 时，平台搜索完全由 9b-5a 的 LOCAL MySQL 引擎承担，功能不受影响。

## 2. 初始化演示 Core 与字段

```bash
# 默认创建 nodeId_demo_from_content 并写入新平台所需字段（幂等，可重复执行）
bash deploy/solr/init-solr.sh

# 自定义 core 名与 Solr 地址
SOLR_URL=http://localhost:8983/solr CORE_NAME=nodeId_19001_from_content bash deploy/solr/init-solr.sh
```

脚本通过 Solr Admin API 完成：等待就绪 → 用 `_default` configset 创建 core →
用 Schema API 增加 `id/title/content_text/biz_type/node_id/form_id/fields_json/create_time` 字段。

> 生产按节点/业务创建 core/collection：命名对齐旧系统 `nodeId_{nodeId}_from_{formId|content}`。
> 新平台「搜索索引管理 → 新建 SOLR 索引」保存后，可在该索引上点「重建」从 form_data/content 灌数据；
> 表单提交/删除会通过 `SearchIndexFormHook` 增量同步（仅对已建索引生效）。

## 3. 字段约定（SolrSearchEngine 写入）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string（uniqueKey） | 业务数据 ID（form_data.id / content.id），字符串化 |
| `title` | text_general | 标题，参与 edismax 检索（权重 ^2） |
| `content_text` | text_general | 正文摘要，参与 edismax 检索 |
| `biz_type` | string | FORM / CONTENT |
| `node_id` | string | 节点雪花 ID（字符串化，避免 JS 精度问题） |
| `form_id` | string | 表单定义 ID（FORM 域） |
| `fields_json` | string | 表单字段快照 JSON 原文 |
| `create_time` | pdate | 写入时间（ISO-8601） |

查询走 `GET /solr/{core}/select`（`q/fl/sort/start/rows/wt=json`），
写入走 `POST /solr/{core}/update?wt=json&commitWithin=...`（JSON 数组），
删除走 update 体 `{"delete":["id1",...]}`。

## 4. 与旧 SolrCloud（SearchService_V3）的兼容

- 旧 V3 集合名 = `nodeName + "_" + coreName`（如 `demo_nodeId_22014_from_273`）。
  新系统 coreName 已含 `nodeId_`，**默认不再加前缀**；若迁移旧集合且旧集合带节点前缀，
  在 `deploy/.env` 设置 `CMPP_SOLR_COLLECTION_PREFIX=demo_`（或对应 nodeName）。
- 旧 V3 同时支持 CloudSolrClient(zkHost) 与 HttpSolrClient(`http://ip:port/{core}`)；
  新引擎统一走 HTTP REST，`CMPP_SOLR_ZK_HOST` 仅作台账/未来扩展预留。
- 节点级搜索主机优先：`search_index.search_host`（对应旧节点 public/privateSearchHosts）
  非空时覆盖全局 `CMPP_SOLR_BASE_URL`。

## 5. 生产 SolrCloud 建议

1. 部署 3+ Solr 节点 + ZooKeeper，创建 collection（`numShards/replicationFactor` 按容量规划）。
2. 后端 `CMPP_SOLR_ENABLED=true`，`CMPP_SOLR_BASE_URL` 指向任一 Solr 节点（或经 Nginx/VIP 负载均衡），
   开启 `CMPP_SOLR_USERNAME/PASSWORD`（Solr Basic Auth + 内网 TLS）。
3. 用 `deploy/solr/init-solr.sh` 的字段清单在每个 collection 建 schema（或上传统一 configset）。
4. 旧 SolrCloud 数据**不建议直接搬迁索引文件**：新平台以业务源数据（form_data/content）为准，
   在「搜索索引管理」对 SOLR 索引执行「重建」即可重灌；旧集合保留并行观察期后再下线（见下线手册）。
5. 备份：`solr create-backup` / 定期快照 collection 与 ZooKeeper 配置；回滚见
   `docs/阶段10d-独立服务切换与下线手册.md`。

## 6. 已知边界（诚实说明）

- 本目录的单机 Solr 仅用于本地/预发验证；**未在本地 macOS 起完整 SolrCloud 集群，也未连接旧生产内网**，
  真实集群的分片/副本/鉴权/性能需在预发与生产按本说明实测。
- 引擎不自动创建 core/collection（避免运行时 Admin 写权限与不可测路径）；core 由本脚本或运维创建。
- 中文分词依赖 Solr 自带 `text_general`（含 CJK 分词）；如需 IK/SmartCN 等分词器，
  需在 Solr 镜像挂载对应插件并调整 schema，属于部署增强，不影响引擎 HTTP 协议。
