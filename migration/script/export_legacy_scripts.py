#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 阶段7 旧脚本/插件只读导出器 (开发者: licx 2026-12)

从旧生产库 fmdb 只读导出以下表到 JSON:
  - cmpp_script            44 条脚本元数据(id/name/nodeid/creator/createdate/intro)
  - cmpp_wf_plugin_def     155 条工作流节点插件配置(动作110/条件45)
  - cmpp_wf_plugin_status   0 条插件状态(预留)

红线: 仅执行 SELECT, 不写库、不 DDL。
用法:
  python3 export_legacy_scripts.py [--out output]
"""
import argparse
import datetime
import json
import os

import pymysql

# 旧生产库连接(只读账号; 口令曾在历史会话明文, 建议后续轮换)
OLD_DB = dict(
    host="rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com",
    port=3306,
    user="<LEGACY_DB_USER>",
    password="CHANGE_ME_LEGACY_DB_PASSWORD",
    database="fmdb",
    charset="utf8mb4",
    connect_timeout=20,
    read_timeout=60,
)

TABLES = ["cmpp_script", "cmpp_wf_plugin_def", "cmpp_wf_plugin_status"]


def normalize(v):
    """datetime/bytes 等转 JSON 可序列化类型。"""
    if hasattr(v, "isoformat"):
        return v.isoformat()
    if isinstance(v, bytes):
        return v.decode("utf-8", "replace")
    return v


def main():
    ap = argparse.ArgumentParser(description="旧 CMPP 脚本/插件只读导出")
    ap.add_argument("--out", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "output"))
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    conn = pymysql.connect(**OLD_DB)
    data = {
        "exportTime": datetime.datetime.now().isoformat(timespec="seconds"),
        "source": "old RDS fmdb (read-only SELECT)",
        "tables": {},
    }
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)
        for table in TABLES:
            cur.execute(f"SELECT * FROM `{table}`")
            rows = cur.fetchall()
            clean = [{k: normalize(v) for k, v in row.items()} for row in rows]
            data["tables"][table] = clean
            print(f"[export] {table}: {len(clean)} rows")
    finally:
        conn.close()

    ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
    path = os.path.join(args.out, f"legacy_scripts_export_{ts}.json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2, default=str)
    print(f"[export] saved: {path}")


if __name__ == "__main__":
    main()
