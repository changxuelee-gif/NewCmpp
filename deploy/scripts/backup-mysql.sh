#!/usr/bin/env bash
# =====================================================================
# CMPP 生产备份脚本 (P0-B, licx 2026-12-22)
# 备份内容: 1) MySQL 全库(mysqldump, 容器内执行, 不依赖宿主机 mysql client)
#           2) 上传目录 named volume(cmpp-upload-data) 打包
# 保留策略: CMPP_BACKUP_KEEP_DAYS(默认 7 天), 超期自动删除
# 用法:
#   bash deploy/scripts/backup-mysql.sh            # 立即备份一次
#   crontab -e  加入每日 02:17 执行(示例):
#     17 2 * * * cd /opt/NewCmpp && bash deploy/scripts/backup-mysql.sh >> deploy/backups/backup.log 2>&1
# 前置: deploy/.env 已配置 MYSQL_ROOT_PASSWORD / CMPP_BACKUP_DIR / CMPP_BACKUP_KEEP_DAYS
# =====================================================================
set -euo pipefail

# 定位工程根目录(deploy/scripts/ 的上两级)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$ROOT_DIR"

# 加载 .env(若存在); 不使用 set -a 导出到全局也可, 这里显式 source
if [ -f deploy/.env ]; then
  # shellcheck disable=SC1091
  set -a; . deploy/.env; set +a
fi

MYSQL_CONTAINER="${MYSQL_CONTAINER:-cmpp-mysql}"
MYSQL_DB="${MYSQL_DATABASE:-cmpp_new}"
MYSQL_USER="${MYSQL_USER:-root}"
MYSQL_PASSWORD="${MYSQL_ROOT_PASSWORD:-}"
UPLOAD_VOLUME="${UPLOAD_VOLUME:-cmpp-new_cmpp-upload-data}"
BACKUP_DIR="${CMPP_BACKUP_DIR:-./backups}"
KEEP_DAYS="${CMPP_BACKUP_KEEP_DAYS:-7}"
# 备份目录相对工程根解析为绝对路径
case "$BACKUP_DIR" in
  /*) ;;
  *) BACKUP_DIR="$ROOT_DIR/$BACKUP_DIR" ;;
esac
mkdir -p "$BACKUP_DIR"

TS="$(date +%Y%m%d_%H%M%S)"
DB_FILE="$BACKUP_DIR/${MYSQL_DB}_${TS}.sql.gz"
UP_FILE="$BACKUP_DIR/upload_${TS}.tar.gz"

log() { echo "[$(date '+%F %T')] $*"; }

# ---------- 0. 前置检查 ----------
if ! docker ps --format '{{.Names}}' | grep -qx "$MYSQL_CONTAINER"; then
  log "ERROR: MySQL 容器 $MYSQL_CONTAINER 未运行, 终止备份。" >&2
  exit 1
fi
if [ -z "$MYSQL_PASSWORD" ]; then
  log "ERROR: 未配置 MYSQL_ROOT_PASSWORD(见 deploy/.env), 终止备份。" >&2
  exit 1
fi

# ---------- 1. MySQL 逻辑备份 ----------
log "开始备份 MySQL 库 $MYSQL_DB -> $DB_FILE"
# --single-transaction: InnoDB 一致性快照不锁表; --routines/--triggers 含存储过程与触发器
docker exec -e MYSQL_PWD="$MYSQL_PASSWORD" "$MYSQL_CONTAINER" \
  mysqldump -u"$MYSQL_USER" \
    --single-transaction --quick --routines --triggers --events \
    --default-character-set=utf8mb4 "$MYSQL_DB" \
  | gzip -9 > "$DB_FILE"
log "MySQL 备份完成: $(du -h "$DB_FILE" | cut -f1)"

# ---------- 2. 上传目录备份(只读挂载 named volume) ----------
# 若上传卷不存在则跳过(首次部署可能尚无上传)
if docker volume inspect "$UPLOAD_VOLUME" >/dev/null 2>&1; then
  log "开始备份上传卷 $UPLOAD_VOLUME -> $UP_FILE"
  docker run --rm \
    -v "$UPLOAD_VOLUME":/data:ro \
    -v "$BACKUP_DIR":/backup \
    alpine:3.20 \
    tar czf "/backup/upload_${TS}.tar.gz" -C /data .
  log "上传目录备份完成: $(du -h "$UP_FILE" | cut -f1)"
else
  log "WARN: 上传卷 $UPLOAD_VOLUME 不存在, 跳过上传目录备份。"
fi

# ---------- 3. 清理超期备份 ----------
log "清理 ${KEEP_DAYS} 天前的备份..."
find "$BACKUP_DIR" -maxdepth 1 -type f \( -name '*.sql.gz' -o -name 'upload_*.tar.gz' \) -mtime "+$KEEP_DAYS" -print -delete

# ---------- 4. 备份完整性快速校验(gzip -t) ----------
if gzip -t "$DB_FILE" 2>/dev/null; then
  log "MySQL 备份 gzip 完整性校验通过。"
else
  log "ERROR: MySQL 备份 gzip 校验失败: $DB_FILE" >&2
  exit 1
fi

log "全部备份完成, 当前备份目录:"
ls -lh "$BACKUP_DIR" | tail -n +2 | awk '{print "  "$9"  "$5}'
