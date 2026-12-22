#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
旧 CMPP 动态发布服务器配置导出器(阶段 10b)
==========================================
开发者: licx 2026-12 全新重构

只读连接旧生产库 fmdb(红线: 仅 SELECT, 不做任何写/DDL), 导出两张"动态发布服务集群配置"表:
  - cmpp_dynamicconfig  (v1, 实测 26 行): 旧 dynetty/dynweb 前端发布服务器配置
      列: id/nodeId/name/svrIp/svrPath/status/ext/dbUrl/dbUser/dbPwd/cache/
          searchReaderIp/searchWriterIp/searchServerName/masterName/sentinelIp/redisPassword/enableSentinel
      语义: 每台动态发布前端服务器的部署路径、数据库连接、搜索读写节点、Redis(含哨兵)连接。
  - cmpp_dynamic2config (v2, 实测 1 行) : DynPlus 新版发布服务配置
      列: id/nodeId/name/svrIp/svrPath/storeName/prefix/redisUrl/ikvUrl/status/haProxyUrl
      语义: 新版发布服务的 Redis/IKV 存储、HAProxy 负载均衡地址。

注意: dbPwd/redisPassword/redisUrl 等为明文敏感信息, 导出 JSON 仅作迁移台账与 10d 部署适配输入,
      请妥善保管 output 目录、迁移完成后轮换旧口令; 本脚本绝不写旧库。

用法:
  python3 export_legacy_dynamic_config.py
输出:
  migration/publish/output/legacy_dynamic_config_export_<yyyyMMddHHmmss>.json
"""
import json
import os
import sys
from datetime import datetime

import pymysql

# 旧生产库(只读)。口令曾明文, 建议后续轮换; 本脚本不写旧库。
OLD_DB = dict(
    host="rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com",
    port=3306, user="<LEGACY_DB_USER>", password="CHANGE_ME_LEGACY_DB_PASSWORD",
    database="fmdb", charset="utf8mb4", connect_timeout=15,
)

OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")

# (旧表名, 导出 source 标记, 敏感列名集合——仅用于控制台脱敏提示, 导出文件保留原值供迁移)
TABLES = [
    ("cmpp_dynamicconfig", "legacy_v1_config", {"dbPwd", "redisPassword"}),
    ("cmpp_dynamic2config", "legacy_v2_config", {"redisUrl"}),
]


def _s(v):
    return None if v is None else str(v)


def export_table(cur, table, source, secret_cols):
    cur.execute(f"SELECT * FROM `{table}`")
    cols = [d[0] for d in cur.description]
    rows = cur.fetchall()
    items = []
    for r in rows:
        item = {c: (None if r[c] is None else str(r[c])) for c in cols}
        item["source"] = source
        items.append(item)
    secret_present = [c for c in cols if c in secret_cols]
    print(f"[export] {table}: {len(items)} 行, {len(cols)} 列; 敏感列(明文已随文件导出, 注意保管): {secret_present}")
    return items, cols


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**OLD_DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)
        all_items = []
        table_meta = {}
        for table, source, secrets in TABLES:
            items, cols = export_table(cur, table, source, secrets)
            all_items.extend(items)
            table_meta[table] = {"source": source, "rows": len(items), "columns": cols}
    finally:
        conn.close()

    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(OUT_DIR, f"legacy_dynamic_config_export_{ts}.json")
    payload = {
        "exportTime": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "stage": "10b-dynamic-config-ledger",
        "sourceDb": "fmdb@rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com:3306",
        "readOnly": True,
        "tables": table_meta,
        "counts": {t: m["rows"] for t, m in table_meta.items()},
        "total": len(all_items),
        "securityNote": "dbPwd/redisPassword/redisUrl 为旧库明文, 仅用于迁移适配; 迁移完成后应轮换并改用环境变量/密钥管理。",
        "items": all_items,
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)
    print(f"[export] 合计 {len(all_items)} 条, 已写出: {out_path}")
    print(f"[export] 文件大小: {os.path.getsize(out_path)} bytes")
    return out_path


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print(f"[export][ERROR] {type(e).__name__}: {e}", file=sys.stderr)
        sys.exit(1)
