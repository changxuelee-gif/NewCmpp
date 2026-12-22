#!/usr/bin/env bash
# =====================================================================
# CMPP 全新重构平台 - 一键本地构建与 Docker Compose 部署 (licx 2026-12)
# 用法: bash deploy/install.sh
# 流程: 检查 JDK17/Maven/Node/pnpm/Docker -> 后端 mvn package -> 前端 pnpm build
#       -> 生成 .env -> docker compose 启动 mysql/redis/minio/admin/nginx -> 健康检查
# 说明: 全部在本机完成构建, 不依赖云端 CI; 生产部署请改用 deploy/docker-compose.yml 并替换密码。
# =====================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

# 阶段10d 可选开关: --with-solr 同时启动本地 Solr 单机(默认不启动, 无 Solr 时平台照常运行)
WITH_SOLR=0
for arg in "$@"; do
  case "$arg" in
    --with-solr) WITH_SOLR=1 ;;
    *) warn "未知参数 $arg(已忽略); 支持: --with-solr" ;;
  esac
done
SOLR_PROFILE=""
if [ "$WITH_SOLR" -eq 1 ]; then SOLR_PROFILE="--profile solr"; fi

GREEN='\033[0;32m'; YELLOW='\033[1;33m'; RED='\033[0;31m'; NC='\033[0m'
info() { echo -e "${GREEN}[CMPP]${NC} $*"; }
warn() { echo -e "${YELLOW}[WARN]${NC} $*"; }
err()  { echo -e "${RED}[ERROR]${NC} $*" >&2; }

# ---------- 1. 检查 JDK17+ ----------
ensure_java17() {
  if java -version 2>&1 | grep -Eq '"(17|21)(\.[0-9]+)?'; then
    info "JDK: $(java -version 2>&1 | head -1)"
    return 0
  fi
  # 本机常见安装路径兜底(macOS Homebrew / 标准 JVM 目录)
  for d in \
    /usr/local/Cellar/openjdk@17/*/libexec/openjdk.jdk/Contents/Home \
    /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
    /Library/Java/JavaVirtualMachines/*17*/Contents/Home \
    /Library/Java/JavaVirtualMachines/*21*/Contents/Home; do
    if [ -x "$d/bin/java" ]; then
      export JAVA_HOME="$d"
      export PATH="$JAVA_HOME/bin:$PATH"
      info "使用 JDK: $JAVA_HOME"
      return 0
    fi
  done
  err "未找到 JDK17+，请安装 JDK17 或设置 JAVA_HOME 后重试。"
  exit 1
}

# ---------- 2. 探测可用 Maven(本机损坏的 3.8.1 自动跳过) ----------
detect_mvn() {
  if command -v mvn >/dev/null 2>&1 && mvn -v >/dev/null 2>&1; then
    echo "mvn"; return 0
  fi
  for m in \
    "$HOME/.m2/wrapper/dists/apache-maven-3.9.6-bin"/*/apache-maven-3.9.6/bin/mvn \
    "$HOME/.m2/wrapper/dists/apache-maven-3.8.3-bin"/*/apache-maven-3.8.3/bin/mvn \
    /opt/homebrew/bin/mvn /usr/local/bin/mvn; do
    if [ -x "$m" ] && "$m" -v >/dev/null 2>&1; then
      echo "$m"; return 0
    fi
  done
  echo ""
}

# ---------- 3. 检查 Node/pnpm ----------
ensure_frontend_toolchain() {
  if ! command -v node >/dev/null 2>&1; then
    err "未找到 Node.js(建议 20/22 LTS)，请先安装。"; exit 1
  fi
  if ! command -v pnpm >/dev/null 2>&1; then
    warn "未找到 pnpm，尝试通过 corepack 启用..."
    corepack enable pnpm || npm install -g pnpm
  fi
  info "Node: $(node -v), pnpm: $(pnpm -v)"
}

# ---------- 4. 检查 Docker ----------
ensure_docker() {
  if ! command -v docker >/dev/null 2>&1; then
    err "未找到 Docker，请安装 Docker Desktop 并启动。"; exit 1
  fi
  if ! docker compose version >/dev/null 2>&1; then
    err "当前 Docker 不支持 compose v2，请升级 Docker Desktop。"; exit 1
  fi
  info "Docker: $(docker --version)"
}

echo "============================================================"
echo "  CMPP 全新重构平台 一键部署 (licx 2026-12)"
echo "  工程目录: $ROOT_DIR"
echo "============================================================"

ensure_java17
ensure_frontend_toolchain
ensure_docker

MVN_BIN="$(detect_mvn)"
if [ -z "$MVN_BIN" ]; then
  err "未找到可用 Maven，请安装 Maven 3.9+ 或设置 MVN 环境变量。"; exit 1
fi
info "Maven: $MVN_BIN"

# ---------- 5. 后端打包 ----------
info "开始后端 Maven 打包(首次会下载依赖, 已配置阿里云镜像)..."
"$MVN_BIN" -DskipTests clean package
if [ ! -f cmpp-admin/target/cmpp-admin.jar ]; then
  err "后端 jar 未生成: cmpp-admin/target/cmpp-admin.jar"; exit 1
fi
info "后端打包完成: cmpp-admin/target/cmpp-admin.jar"

# ---------- 6. 前端构建 ----------
info "开始前端依赖安装与构建..."
(
  cd frontend
  if [ ! -d node_modules ]; then
    pnpm install --registry=https://registry.npmmirror.com
  fi
  pnpm build
)
if [ ! -f frontend/dist/index.html ]; then
  err "前端 dist/index.html 未生成"; exit 1
fi
info "前端构建完成: frontend/dist"

# ---------- 7. 环境变量 ----------
if [ ! -f deploy/.env ]; then
  cp deploy/.env.example deploy/.env
  info "已生成 deploy/.env(默认密码仅用于本机演示, 生产请修改)"
fi

# ---------- 8. 启动容器 ----------
if [ "$WITH_SOLR" -eq 1 ]; then
  info "启动 Docker Compose 服务(mysql/redis/minio/cmpp-admin/nginx/solr 单机)..."
else
  info "启动 Docker Compose 服务(mysql/redis/minio/cmpp-admin/nginx; 未启用 Solr, 需要时加 --with-solr)"
fi
# $SOLR_PROFILE 在未启用时为空串, 启用时为 --profile solr
docker compose -f deploy/docker-compose.yml up -d --build $SOLR_PROFILE

# ---------- 9. 等待后端健康 ----------
info "等待后端启动并通过健康检查(最多 150s)..."
READY=0
for i in $(seq 1 30); do
  if curl -fsS http://127.0.0.1:8080/actuator/health >/dev/null 2>&1; then
    READY=1; break
  fi
  sleep 5
done

echo ""
echo "============================================================"
if [ "$READY" -eq 1 ]; then
  echo -e "${GREEN}  部署成功!${NC}"
else
  warn "后端健康检查未在超时内通过, 请查看日志: docker compose -f deploy/docker-compose.yml logs -f cmpp-admin"
fi
echo "  前端首页      : http://localhost"
echo "  后端 API      : http://localhost:8080"
echo "  接口文档      : http://localhost:8080/doc.html"
echo "  默认登录账号  : admin / Admin@123"
echo "  MinIO 控制台  : http://localhost:9001  (cmppminio / CmppMinio@2026)"
if [ "$WITH_SOLR" -eq 1 ]; then
  echo "  Solr 控制台   : http://localhost:8983/solr  (单机演示; 生产建议外接 SolrCloud)"
fi
echo "  停止服务      : docker compose -f deploy/docker-compose.yml down"
echo "============================================================"
