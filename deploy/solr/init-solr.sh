#!/usr/bin/env bash
# =====================================================================
# CMPP 阶段10d - Solr Core 初始化(幂等) (licx 2026-12)
# 作用: 等待 Solr 就绪 -> 用 _default configset 创建 core -> Schema API 增加新平台字段
# 用法:
#   bash deploy/solr/init-solr.sh
#   SOLR_URL=http://localhost:8983/solr CORE_NAME=nodeId_19001_from_content bash deploy/solr/init-solr.sh
# 说明: 仅用于本地/预发; 生产 SolrCloud 请改用 collection API 并按节点规划分片副本。
# =====================================================================
set -euo pipefail

SOLR_URL="${SOLR_URL:-http://127.0.0.1:8983/solr}"
CORE_NAME="${CORE_NAME:-nodeId_demo_from_content}"
# Solr 9 官方镜像默认 configset 名
CONFIGSET="${CONFIGSET:-_default}"

echo "[CMPP-Solr] 目标: $SOLR_URL  core: $CORE_NAME"

# 1. 等待 Solr admin 接口就绪(最多 60s)
READY=0
for i in $(seq 1 30); do
  if curl -fsS "${SOLR_URL}/admin/info/system?wt=json" >/dev/null 2>&1; then
    READY=1; break
  fi
  sleep 2
done
if [ "$READY" -ne 1 ]; then
  echo "[ERROR] Solr 未在 60s 内就绪: $SOLR_URL" >&2
  exit 1
fi
echo "[CMPP-Solr] Solr 已就绪"

# 2. 判断 core 是否已存在
EXISTS=$(curl -fsS "${SOLR_URL}/admin/cores?action=STATUS&core=${CORE_NAME}&wt=json" 2>/dev/null \
  | python3 -c 'import sys,json;
try:
    d=json.load(sys.stdin); print("1" if d.get("status",{}).get("'${CORE_NAME}'") else "0")
except Exception: print("0")' 2>/dev/null || echo "0")

if [ "$EXISTS" != "1" ]; then
  echo "[CMPP-Solr] 创建 core: $CORE_NAME (configset=$CONFIGSET)"
  curl -fsS "${SOLR_URL}/admin/cores?action=CREATE&name=${CORE_NAME}&configSet=${CONFIGSET}&wt=json" >/dev/null
  sleep 3
else
  echo "[CMPP-Solr] core 已存在, 跳过创建: $CORE_NAME"
fi

# 3. 幂等增加字段(Schema API; 已存在的字段 Solr 返回 400/已存在, 这里逐条容错)
add_field() {
  local name="$1" type="$2"
  local body
  body=$(python3 -c 'import json,sys; print(json.dumps({"add-field":{"name":sys.argv[1],"type":sys.argv[2],"stored":True,"indexed":True}}))' "$name" "$type")
  local code
  code=$(curl -s -o /tmp/solr_field_resp.json -w '%{http_code}' -X POST \
    "${SOLR_URL}/${CORE_NAME}/schema?wt=json" \
    -H 'Content-Type: application/json' -d "$body")
  if [ "$code" = "200" ]; then
    echo "[CMPP-Solr]   + 字段 $name ($type)"
  else
    # 已存在属正常(幂等); 其它错误打印响应便于排查
    if grep -qi "already exists" /tmp/solr_field_resp.json 2>/dev/null; then
      echo "[CMPP-Solr]   = 字段已存在 $name"
    else
      echo "[WARN] 字段 $name 增加失败 HTTP $code: $(cat /tmp/solr_field_resp.json 2>/dev/null | head -c 300)"
    fi
  fi
}

add_field title        text_general
add_field content_text text_general
add_field biz_type     string
add_field node_id      string
add_field form_id      string
add_field fields_json  string
add_field create_time  pdate

# 4. 校验
echo "[CMPP-Solr] 校验 core 状态:"
curl -fsS "${SOLR_URL}/admin/cores?action=STATUS&core=${CORE_NAME}&wt=json" \
  | python3 -c 'import sys,json; d=json.load(sys.stdin); c=d.get("status",{}).get("'${CORE_NAME}'",{}); print("  core:", "'${CORE_NAME}'", "| instanceDir:", c.get("instanceDir","-"))' 2>/dev/null || true

echo "[CMPP-Solr] 完成。可在 CMPP 搜索索引管理新建 engine=SOLR、coreName=${CORE_NAME} 的索引并重建。"
