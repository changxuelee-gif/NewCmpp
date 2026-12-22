# 阶段19 P0 生产上线准备与 #40/#49 窗口执行 Runbook

> 开发者：licx　日期：2026-12-22　工程：`/Users/licx/Documents/workplace/cmppcode/cmpp-new`
> 目的：把整体进度报告中的 **P0 项**落到可执行清单。本地能独立闭环的（Redis 会话、安全加固、备份脚本、清理脚本、部署演练）已在本批完成；**#40 旧服务真实下线、#49 物理拓扑远程验证依赖生产/预发窗口，本 Runbook 给出窗口内逐步操作、所需输入与回滚，不谎称已完成。**

---

## 0. P0 总览与状态

| 编号 | 事项 | 状态 | 说明 |
|---|---|---|---|
| P0-A | Sa-Token Redis 持久会话 | ✅ 本地完成并验证 | 引入 `sa-token-redis-jackson`；重启后端旧 token 仍 code=0，会话落 `Authorization:login:token:*`，TTL 24h |
| P0-B | 生产安全加固 | ✅ 配置完成 | `application-prod.yml`、CORS 白名单、`.env.example`、compose 健康检查/日志轮转/资源上限、Nginx 安全头/文档内网限制、HTTPS 示例、备份脚本 |
| P0-C | 云主机 Linux Docker 部署演练 | 🟡 构建/静态已验证，容器起栈待特权 ECS | 2026-12-22 MCP 受限容器实测：后端/前端 Linux 构建✅、compose 校验✅、镜像拉取✅；`docker run` 受非特权限制❌（见 9.1）；完整起栈需特权 ECS（建议 4C8G/40G+） |
| P0-D | SMOKE 残留清理 | 🟡 脚本就绪/待确认 | `deploy/scripts/clean-smoke-residue.sql` 默认只 SELECT；实际行数与删除需确认（见第 4 节） |
| P0-E | #40/#49 生产窗口 Runbook | ✅ 本文档 | 见第 5、6 节；**阻塞在生产/预发窗口与访问凭证** |
| P0-F | 真实旧数据迁移 + 授权清洗 | ⏳ 待窗口 | 旧库只读连接、`sys_user_node`/角色授权、`node_id` 口径清洗（见第 7 节） |
| P0-G | 生产安全基线 | ⏳ 待上线 | 换口令、HTTPS、`/doc.html` 收敛、actuator、备份、MySQL/上传目录（见第 8 节 checklist） |

---

## 1. P0-A 验证结论（Redis 会话）

- 依赖：根 pom `dependencyManagement` 与 `cmpp-framework/pom.xml` 引入 `cn.dev33:sa-token-redis-jackson:1.39.0`，复用 `spring-boot-starter-data-redis` 连接工厂。
- 配置：`application.yml` 的 `sa-token.timeout/active-timeout` 支持 `CMPP_SA_TOKEN_TIMEOUT` / `CMPP_SA_TOKEN_ACTIVE_TIMEOUT`；Redis DAO 由 starter 自动装配，无需手写。
- 实测（本地 media-ai-redis:6379 无密码）：
  1. admin 登录成功，Redis 出现 `Authorization:login:token:<uuid>` 与 `Authorization:login:session:<userId>`；
  2. 重启后端（kill 旧 PID → 新 jar 启动，约 75–86s UP）；
  3. **重启前 token 调 `/api/v1/auth/userinfo` code=0、`/api/v1/system/menus/list` 返回 111 条菜单、`/api/v1/script/threads/running-count` code=0**；
  4. 无 token 访问受保护接口返回 401；token key TTL≈86268s（24h 滑动）。
- 生产注意：compose 内 Redis 已设密码（`REDIS_PASSWORD`），后端经 `CMPP_REDIS_PASSWORD` 注入；多实例共享同一 Redis 即实现会话共享。**Redis 必须开启持久化（compose 已 `--appendonly yes` + named volume），否则 Redis 重启仍会丢会话。**

---

## 2. P0-B 交付清单（安全加固）

| 文件 | 作用 |
|---|---|
| `cmpp-admin/src/main/resources/application-prod.yml` | 生产 profile：关闭 Knife4j/Swagger、错误信息不回传堆栈、`forward-headers-strategy=native`、actuator 仅 health/info、Sa-Token 2h/30min、CORS 由环境变量白名单控制 |
| `cmpp-framework/.../config/CorsConfig.java` | 支持 `cmpp.cors.allowed-origins`；默认 `*` 仅 dev，prod 空值不注册 CORS（同源 Nginx），精确来源走白名单 |
| `deploy/.env.example` | 强口令生成提示（`openssl rand -hex 16`）、CORS/会话/HTTPS/备份变量、生产必改警告 |
| `deploy/docker-compose.yml` | 后端 healthcheck（start_period 90s）、nginx 依赖 healthy、json-file 日志轮转、mem_limit、443 端口与 ssl 卷、补全 prod 环境变量 |
| `deploy/Dockerfile.admin` | 安装 curl 供 HEALTHCHECK |
| `deploy/nginx/conf.d/cmpp.conf` | 安全响应头、gzip、assets 长缓存、`/doc.html` 与 `/actuator` 内网白名单/拒绝、隐藏版本号 |
| `deploy/nginx/conf.d/cmpp-ssl.conf.example` | 80→443 跳转、TLS1.2/1.3、HSTS、安全头、证书挂载说明 |
| `deploy/scripts/backup-mysql.sh` | 容器内 `mysqldump --single-transaction` + 上传卷打包 + 保留天数清理 + gzip 完整性校验 |
| `deploy/scripts/clean-smoke-residue.sql` | SMOKE 残留只读预览 + 事务内删除模板（默认注释） |

> 说明：`application-prod.yml` 由 compose 的 `SPRING_PROFILES_ACTIVE=prod` 激活；本地裸跑默认 `dev`（`application.yml` 主配置），不受影响。

---

## 3. P0-C 云主机 Linux 部署演练（窗口/环境就绪后执行）

**目标**：在一台干净 Linux（建议 Ubuntu 22.04/24.04，4C8G、40G 磁盘、开放 80/443/8080 安全组）验证 `install.sh` 与 compose 全链路，暴露 Linux 专属问题。

### 3.1 前置
```bash
# 安装 Docker Engine + compose v2(以 Ubuntu 为例, 按官方源)
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker $USER && newgrp docker
docker compose version    # 需 v2
# 安装 JDK17 / Maven3.9 / Node20+pnpm(install.sh 会自检; 也可只走"预构建 jar"路线)
```

### 3.2 路线 A：云主机完整构建（推荐，验证 install.sh）
```bash
git clone https://gitee.com/yrCode/new-cmpp.git   # 国内更快; 或 github.com/changxuelee-gif/NewCmpp
cd new-cmpp
bash deploy/install.sh                 # 自动 mvn package + pnpm build + 生成 .env + compose up
# 若云主机内存 <4G, Maven/Node 构建可能 OOM: 加 swap 或改用路线 B
```
验收：
```bash
docker compose -f deploy/docker-compose.yml ps          # 5 服务 healthy(running)
curl -s http://127.0.0.1:8080/actuator/health           # {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1/   # 200 前端
# 浏览器开 http://<云主机IP> 用 admin/Admin@123 登录(首次登录后改密)
```

### 3.3 路线 B：Mac 预构建产物上传（云主机不联网编译，资源紧张时）
```bash
# Mac 本地已生成 cmpp-admin/target/cmpp-admin.jar 与 frontend/dist
# 上传到云主机同路径(示例 rsync, 替换 user@host)
rsync -avz cmpp-admin/target/cmpp-admin.jar user@host:/opt/new-cmpp/cmpp-admin/target/
rsync -avz frontend/dist/ user@host:/opt/new-cmpp/frontend/dist/
# 云主机上仅起 compose(镜像内 COPY jar, 不构建)
cd /opt/new-cmpp && cp deploy/.env.example deploy/.env && vi deploy/.env
docker compose -f deploy/docker-compose.yml up -d --build
```

### 3.4 演练记录要求（完成后回填本文件第 9 节）
- 实际 OS/规格、Docker 版本、构建耗时、各容器健康状态；
- 遇到的问题与修复（如 Linux 路径、文件权限、时区、内存、安全组、镜像拉取）；
- 登录/验证码/核心接口（表单、工作流、脚本线程、运行时门户）冒烟结果；
- 备份脚本试跑：`bash deploy/scripts/backup-mysql.sh`，确认 `deploy/backups/` 生成 `.sql.gz` 与 `upload_*.tar.gz`。

---

## 4. P0-D SMOKE 残留清理（需确认，不擅自删除）

### 4.1 只读盘点（Docker 恢复后在 Mac 本地执行；生产库同理替换连接）
```bash
docker exec cmpp-mysql mysql -uroot -p'Cmpp@2026' cmpp_new -e "
SELECT 'portal_config' t, COUNT(*) n FROM node_portal_config WHERE node_code LIKE 'SMOKE%'
UNION ALL SELECT 'sys_node', COUNT(*) FROM sys_node WHERE node_code LIKE 'SMOKE%'
UNION ALL SELECT 'sys_user_node', COUNT(*) FROM sys_user_node un JOIN sys_node n ON n.id=un.node_id WHERE n.node_code LIKE 'SMOKE%';"
```
> 历史记录：阶段11 报告记载 `SMOKE10A/SMOKE10C` 约 9 行 `node_portal_config` 残留；本次因 Mac Docker Desktop 守护进程卡顿（`docker version` 超时）未取到最新行数，**不臆造数字**。

### 4.2 清理（确认预览无误后）
- 脚本：`deploy/scripts/clean-smoke-residue.sql`，默认仅 SELECT；
- 执行：`docker exec -i cmpp-mysql mysql -uroot -p'...' cmpp_new < deploy/scripts/clean-smoke-residue.sql`；
- 确认行数后，手动放开第 2 段 `START TRANSACTION; DELETE ...; SELECT ROW_COUNT(); COMMIT;`；
- **生产执行前必须先跑 `backup-mysql.sh` 备份**；只匹配 `SMOKE%`，不触碰真实节点 19001/19002/19003。

---

## 5. P0-E #40 旧独立服务真实下线（生产/预发窗口）

> 详细六步与分服务清单见 **`docs/阶段10d-独立服务切换与下线手册.md` 第 4–6 节**，此处给窗口内执行顺序与回滚要点，不重复全文。

### 5.1 窗口前准备（不影响旧系统，可提前做）
1. 备份旧库与关键配置（旧 MySQL、`cmpp_script` 脚本目录、`script_dir` 文件仓库、Mongo 门户源）。
2. 新系统在预发完成 P0-C 部署演练与全量冒烟；`deploy/.env` 全部强口令、HTTPS 就绪。
3. 梳理旧服务依赖矩阵（阶段12 决策矩阵）：dynetty/dynweb_fm/DynPlus、Cmpp_Image、solrcloud、mailer、reportdata、varnish、loadbalance。
4. 准备回滚：旧进程启动命令、旧 Nginx/负载配置、旧库备份恢复步骤、DNS/负载切回脚本。

### 5.2 窗口内标准六步（每个服务独立灰度，勿一次性全停）
1. **盘点**：确认进程、端口、配置、流量来源、依赖方（`ps -ef | grep`、`ss -lntp`、访问日志 TOP URI）。
2. **适配**：新系统对应模块已就绪（dynetty→publish 运行时；Cmpp_Image→资源库+MinIO；solrcloud→SolrSearchEngine/本地引擎；varnish/loadbalance→Nginx+可选 CDN；mailer/reportdata 见 10d 第 5.5/5.6 谨慎项）。
3. **灰度**：先切 1 个节点/小流量到新系统，双跑比对（页面、接口、发布、图片、搜索结果）。
4. **切流**：Nginx/负载/DNS 逐步把流量切到新系统，旧服务保留热备但不再接新流量。
5. **观察**：至少观察一个业务周期（建议 24–72h），盯错误率、慢查询、发布成功率、图片/搜索/邮件（若保留）。
6. **下线**：确认无回滚需求后停旧进程、归档配置与数据、释放端口与资源；保留可恢复备份。

### 5.3 回滚触发条件与动作
- 触发：核心业务（登录/表单/工作流/发布/支付或关键回调）错误率超阈值、数据不一致、性能严重劣化且 30min 内无法修复。
- 动作：负载/DNS 切回旧 Nginx/旧节点 → 启动旧进程 → 恢复旧配置 → 必要时恢复旧库备份 → 验证旧系统恢复；新系统保留现场日志用于复盘。
- **mailer（邮件）与 reportdata（报表）业务口径未确认前不建议立即下线**（10d 第 5.5/5.6）。

---

## 6. P0-E #49 物理拓扑远程验证（生产/预发窗口）

> 本地无独立 CmppRT/NoSQL/SolrCloud 实例，**未凭空造服务**；以下为窗口内验证清单。代码适配已在阶段10a–10d/18c 落地。

### 6.1 节点物理环境（NodeEnvService / EnvPlugin / 动态数据源）
1. 在预发节点配置真实 `NodeEnv`（主机、端口、CmppRT URL、NoSQL host、数据源 master/slave、Solr、env 标签）。
2. 调 `NodeEnvService.refresh(nodeId)` 触发远程热更新，核对：
   - 节点环境快照（`NodeEnvSnapshot`）字段与旧 `Node` 表一致；
   - `EnvPlugin` 在脚本内读取 env 标签/变量正确；
   - 动态数据源 `NodeDataSourceRouter` 按节点路由 master/slave，连接池健康、读写分离生效。
3. 验证失败时的优雅降级（不可达时不拖垮主流程，记录告警）。

### 6.2 CmppRT 远程运行时与跨节点脚本线程（18c 边界）
- **单体节点内**线程注册表/协作式中断已在 18c 完成并冒烟（`/api/v1/script/threads/*`）。
- **跨节点 daemon 线程合并/远程中断**（对齐老 `ScriptThreadAction.list/interrupt` 的 `cmpp.daemonize.baseurl` HTTP 拉取）**归 #49**，窗口内验证：
  1. 预发部署 ≥2 个 cmpp-admin 节点（或模拟 daemon），配置 `cmpp.daemonize.baseurl`；
  2. 节点 A 提交长任务，节点 B 的线程列表能经 HTTP 合并展示（含 `daemonFlag`）；
  3. 从节点 B 对节点 A 线程发中断，远程转发命中、状态回传 KILLED；
  4. 验证鉴权（节点间调用令牌/内网隔离）、超时与失败降级（daemon 不可达时本节点列表仍可用）。
- 若窗口内不做跨节点合并，**保持 18c 单体语义并在文档/UI 明确提示**（当前 thread.vue 顶部已诚实说明）。

### 6.3 NoSQL / SolrCloud
- `Node.nosqlHost` 对应 NoSQL（旧 Mongo/Redis 类）：确认新系统是否需要直连；当前订阅/缓存主要用 MySQL+Redis，若业务依赖旧 NoSQL 数据，需先做数据迁移与访问适配，不臆造。
- SolrCloud：按 10d 第 3.3 节核对旧 collection 命名、分组/游标/stats 差异；新 `SolrSearchEngine` 默认关闭、未启用时本地引擎兜底。

### 6.4 所需外部输入（阻塞项，需用户提供）
1. 生产/预发 Linux 主机与 Docker 环境（P0-C）、安全组/域名/证书。
2. 旧系统只读数据库连接（RDS/自建 MySQL）、`script_dir` 文件仓库与 Mongo 门户源访问。
3. 旧服务进程/配置/负载入口的访问权限（#40 灰度与回滚）。
4. 预发 CmppRT/NoSQL/SolrCloud 实例与 `cmpp.daemonize.baseurl`（#49）。
5. 业务方对 mailer/reportdata/旧 Android `.html` 接口的去留确认。

---

## 7. P0-F 真实旧数据迁移与授权清洗（窗口）

1. **旧库只读导出**：沿用阶段13a `migration/authority` 只读导出→幂等导入范式，先在预发跑全量 14 域迁移并做行数/抽样/校验和比对。
2. **用户与授权**：
   - 旧用户迁移后默认无功能角色与 `sys_user_node` 授权，需按旧 `authority`/用户组补角色与节点授权（阶段9b-6b/13a）；
   - 旧密码哈希兼容登录后立即升级 BCrypt（已实现）；
   - 普通用户登录后核对仅见授权节点（DataScopeHelper + 菜单权限过滤）。
3. **node_id 口径清洗**：`data_scope=2`（本节点）开启前，统一 `node_id` 为新雪花主键口径（旧 `ScriptDef.node_id` 为旧编码 19001，不自动回填）；先在预发用 SQL 核对各表 node_id 分布。
4. **门户真实源**：旧 sysMenu/runtimeConfig/welcomeUrl/topBar 若在 `script_dir` 文件仓库或 Mongo，用迁移器 `--script-dir`/Mongo 源补录；旧 jhtml URL 与新路由做业务绑定（阶段15/17 已支持节点配置驱动菜单）。
5. **表单/工作流/脚本历史**：`frm_*` 表单 JSON、12 套 WorkFlow→BPMN+DI、`cmpp_script` 44 条元数据与 dynPage 数据池源码补录。

---

## 8. P0-G 生产上线安全 Checklist（上线前逐项打勾）

- [ ] `deploy/.env` 全部默认口令替换为 `openssl rand -hex 16` 强随机值（MySQL/Redis/MinIO）。
- [ ] admin 默认口令 `Admin@123` 首次登录修改；删除/禁用多余演示账号。
- [ ] 启用 HTTPS（`cmpp-ssl.conf.example`），80→443，HSTS；安全组仅放行 80/443，8080/3306/6379/9000/9001 不对公网开放。
- [ ] `CMPP_CORS_ALLOWED_ORIGINS` 按实际域名配置（同源则留空）。
- [ ] 生产 profile 下 `/doc.html`、`/swagger-ui`、`/v3/api-docs` 关闭（后端 knife4j.enable=false + Nginx 内网白名单双保险）；`/actuator` 仅 health/info 且 Nginx 拒绝其余。
- [ ] Sa-Token 会话走 Redis（P0-A），Redis 开启 appendonly 持久化与密码；多实例共享。
- [ ] 备份：`backup-mysql.sh` 加入 crontab（每日），验证 `.sql.gz` 可恢复；上传目录卷纳入备份；定期做一次恢复演练。
- [ ] MySQL 定期备份与 binlog、上传目录磁盘监控；日志轮转（compose 已配 10m×3）。
- [ ] 服务器时间同步（Asia/Shanghai）、时区、文件权限（`deploy/.env` chmod 600，证书 chmod 600）。
- [ ] 启动 `docker compose ps` 全 healthy；`/actuator/health` UP；登录/表单/工作流/脚本/运行时门户冒烟通过。
- [ ] 旧系统回滚预案与备份就绪（第 5.3 节）；灰度与观察窗口排期。
- [ ] 旧生产库曾在盘点中明文出现的口令已轮换（README 第十一节第 9 条）。

---

## 9. 演练与窗口执行记录（执行后回填）

| 日期 | 事项 | 环境 | 结果 | 问题/修复 | 执行人 |
|---|---|---|---|---|---|
| 2026-12-22 | P0-A Redis 会话本地验证 | Mac 本地 Docker | ✅ 重启不丢登录态 | 无 | licx |
| 2026-12-22 | P0-B 配置/脚本静态校验 | Mac 本地 | ✅ `bash -n`、`docker compose config -q` 通过 | 无 | licx |
| 2026-12-22 | P0-C 云主机 Linux 演练（MCP 受限容器 vm） | Ubuntu22.04 4C7.9G/9.7G | 🟡 后端/前端 Linux 构建✅、compose 校验✅、镜像拉取✅；容器运行时受非特权限制❌（详见 9.1） | 修复前端 pnpm 跨版本构建配置（package.json onlyBuiltDependencies）与 `deploy/install.sh` 5 处；完整起栈待特权 ECS | licx |
| 待填 | P0-D SMOKE 清理 |  |  |  |  |
| 待填 | #40 灰度/下线 |  |  |  |  |
| 待填 | #49 远程拓扑验证 |  |  |  |  |

### 9.1 P0-C 云主机 Linux 部署演练实测（2026-12-22，MCP 云主机 vm）

**环境**：Ubuntu 22.04.5 x86_64，4C / 7.9G 内存 / 9.7G 磁盘（overlay），PID1=`dumb-init`（**无 systemd**），sudo 免密；Node v22.24.0、pnpm 11.7.0、git 2.34.1；初始无 Docker/JDK17/Maven。

**已验证通过（干净 Linux 构建与编排链路）**：

1. 工具链：apt 安装 `docker.io 29.1.3` + `docker-compose-v2 2.40.3` + `openjdk-17-jdk-headless 17.0.21`；Maven 3.9.9 解压至 `/opt/apache-maven-3.9.9`（阿里云 mirror，`mvn -v` 自动使用 JDK17）。
2. 后端：`mvn -B -DskipTests clean package` **BUILD SUCCESS**（1m46s），产物 `cmpp-admin/target/cmpp-admin.jar` 71M。
3. 前端（云主机 pnpm 11.7）：`pnpm install` EXIT=0、`pnpm run build` EXIT=0（16.9s，`dist/` 3.5M）；跨版本入库方案见下方“修复 1”。
4. 编排：`docker compose -f deploy/docker-compose.yml --env-file deploy/.env.example config -q` 通过（YAML/变量插值/compose v2 语法）。
5. 镜像仓库：`docker pull hello-world` 成功（docker hub 出站可达，本机无需 registry mirror）。

**容器运行时阻塞（非特权容器，三重限制实测）**：

- dockerd 默认 bridge 启动失败：`iptables ... can't initialize iptables table 'nat': Permission denied`（缺 `CAP_NET_ADMIN`）。
- `--bridge=none --iptables=false` 可启动 daemon（Server 29.1.3，overlayfs），但 `docker run` 失败：overlayfs `mount ... invalid argument`（缺 `CAP_SYS_ADMIN`，overlay 快照层不可用）。
- 切 `--storage-driver=vfs` 后仍失败：`failed to create default sandbox ... failed to set into network namespace ... operation not permitted`（netns/netlink 被禁；`--network host` 同样触发 libnetwork sandbox 创建）。
- 本机无 `/dev/net/tun`、无 `kernel.unprivileged_userns_clone`，rootless 路线亦不具备。

**结论**：该 MCP 云主机是严格受限的非特权容器，**dockerd 可启动、镜像可拉取，但无法运行任何容器**，故 compose 五服务起栈 / 健康检查 / 登录冒烟 / 备份试跑无法在本机完成。P0-C 的“代码在干净 Linux 可构建、编排文件合法、镜像仓库可达”已验证；**完整容器部署需一台特权 Linux 主机（真实 ECS/裸金属，root 或完整 capability，建议 4C8G/40G+，开放 80/443/8080）**，按第 3.2 节路线 A 或 3.3 节路线 B 执行并回填 9.2。

**演练中修复的交付物缺陷（已随本次提交）**：

1. **前端 pnpm 跨版本构建批准（含 CI 修复）**：云主机 pnpm 11.7 首次 install 自动生成 `frontend/pnpm-workspace.yaml`，其 `allowBuilds: {pkg: set this to true or false}` 为字符串占位，pnpm 11 判定未批准 → `ERR_PNPM_IGNORED_BUILDS`、install 退出码 1 并拦截 `pnpm build` 依赖校验；e6c15cd 一度写入 `allowBuilds: {pkg: true}` 布尔映射，但该键为 pnpm 11 格式，**CI 使用 pnpm 9 时报 `ERR_PNPM_INVALID_WORKSPACE_CONFIGURATION: packages field missing or empty`（e6c15cd 前端 job 失败根因）**。最终删除该 yaml，改用 pnpm 9/10/11 通用的 `frontend/package.json` → `pnpm.onlyBuiltDependencies`（esbuild、@parcel/watcher、vue-demi）；在 Mac pnpm 9.0.0 复现 `pnpm install --frozen-lockfile` 与 `pnpm build` 均 EXIT=0，CI 前端链路恢复。
2. `deploy/install.sh`：①日志函数定义前移到参数解析之前（原脚本未知参数会在 `warn` 定义前调用而 `command not found`）；②`ensure_java17` 补 Linux `/usr/lib/jvm/java-17/21-openjdk-*` 兜底；③`detect_mvn` 支持 `$MVN` 环境变量与 `/opt/apache-maven-*`、`/usr/share/maven`；④`ensure_docker` 增加 `docker info` daemon 运行检查与无 systemd / docker 组权限提示；⑤末尾接口文档提示由 `doc.html` 改为“prod profile 已关闭 knife4j”。

**特权 ECS 复现清单（路线 A）**：

```bash
# 1) 安装 Docker Engine + compose v2(官方源或阿里云镜像), 启动并确认 `docker info` 正常
# 2) 安装 JDK17、Maven3.9+、Node20+、pnpm(或改用路线 B 上传预构建 jar/dist)
git clone https://gitee.com/yrCode/new-cmpp.git && cd new-cmpp
bash deploy/install.sh            # 构建 + compose up; 若 daemon 未起先按脚本提示启动
docker compose -f deploy/docker-compose.yml ps
curl -s http://127.0.0.1:8080/actuator/health     # 期望 {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1/   # 期望 200
# 3) admin/Admin@123 登录冒烟; bash deploy/scripts/backup-mysql.sh 验证 deploy/backups/*.sql.gz
```

> 注意：`install.sh` 末尾健康检查访问宿主 8080；若宿主 8080 被平台代理占用（本次 MCP vm 的 caddy 占用 `*:8080`、`127.0.0.2:80/443`），需在 compose 调整端口映射，或在干净 ECS 执行。

### 9.2 特权 ECS / 预发环境 compose 起栈记录（待执行）

| 日期 | 环境 | 镜像拉取 | 五服务 healthy | 健康检查 | 登录冒烟 | 备份脚本 | 问题/修复 | 执行人 |
|---|---|---|---|---|---|---|---|---|
| 待填 |  |  |  |  |  |  |  |  |

---

## 10. 复现命令速查

```bash
# 本地后端(带 DB 口令; Redis 用默认 127.0.0.1:6379 无密码)
cd cmpp-new
export JAVA_HOME=/usr/local/Cellar/openjdk@17/17.0.19/libexec/openjdk.jdk/Contents/Home
CMPP_DB_PASSWORD='Cmpp@2026' nohup "$JAVA_HOME/bin/java" -jar cmpp-admin/target/cmpp-admin.jar > /tmp/cmpp-backend.log 2>&1 &

# 校验 compose 配置(不启动)
docker compose -f deploy/docker-compose.yml --env-file deploy/.env.example config -q

# 备份(容器内 mysqldump + 上传卷)
bash deploy/scripts/backup-mysql.sh

# SMOKE 只读预览
docker exec cmpp-mysql mysql -uroot -p'Cmpp@2026' cmpp_new -e "SELECT id,node_code,node_name FROM node_portal_config WHERE node_code LIKE 'SMOKE%';"

# 云主机部署(路线 A)
git clone https://gitee.com/yrCode/new-cmpp.git && cd new-cmpp && bash deploy/install.sh
```

> 本文档与 `docs/阶段10d-独立服务切换与下线手册.md`、`README.md` 第十一节"已知边界"配套；#40/#49 在生产/预发窗口完成前，任务状态保持 in_progress，不标记完成。
