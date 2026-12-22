#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段13b XList 旧系统列表视图配置只读导出器。
开发者: licx 2026-12 全新重构

旧系统对应表: cmpp_listConfig(listId PK auto, formId, name, config TEXT/JSON)
  - config 为旧设计器 listManage_*.ftl collectListCfg 产出的完整 JSON;
  - sourceType=default/sql/url, 含 columns/search/searchSvr/buttons/注入/serverInject 等。

安全红线:
  1) 仅执行 SELECT, 不写/不改旧库; 建议使用只读账号;
  2) 连接参数全部来自命令行/环境变量, 不在脚本内硬编码生产口令;
  3) 导出文件含业务配置(可能含 SQL/脚本), 按敏感配置妥善保管。

用法:
  python3 export_legacy_xlist.py \
    --host rm-xxxx.mysql.rds.aliyuncs.com --port 3306 \
    --user <LEGACY_DB_USER> --password '***' --database cmpp \
    --out output/legacy_xlist.jsonl
  # 也可用环境变量: CMPP_LEGACY_DB_HOST/PORT/USER/PASSWORD/NAME
"""
import argparse
import json
import os
import sys
from datetime import datetime

try:
    import pymysql
except ImportError:
    print("缺少 pymysql, 请先: pip3 install pymysql", file=sys.stderr)
    sys.exit(2)


def main():
    ap = argparse.ArgumentParser(description="旧 cmpp_listConfig 只读导出为 JSONL")
    ap.add_argument("--host", default=os.environ.get("CMPP_LEGACY_DB_HOST", "127.0.0.1"))
    ap.add_argument("--port", type=int, default=int(os.environ.get("CMPP_LEGACY_DB_PORT", "3306")))
    ap.add_argument("--user", default=os.environ.get("CMPP_LEGACY_DB_USER", "root"))
    ap.add_argument("--password", default=os.environ.get("CMPP_LEGACY_DB_PASSWORD", ""))
    ap.add_argument("--database", default=os.environ.get("CMPP_LEGACY_DB_NAME", "cmpp"))
    ap.add_argument("--table", default="cmpp_listConfig")
    ap.add_argument("--out", default="")
    args = ap.parse_args()

    conn = pymysql.connect(host=args.host, port=args.port, user=args.user,
                           password=args.password, database=args.database,
                           charset="utf8mb4", cursorclass=pymysql.cursors.DictCursor,
                           connect_timeout=10, read_timeout=60)
    try:
        with conn.cursor() as cur:
            # 只读: 仅 SELECT, 显式列名避免表结构差异
            cur.execute(
                f"SELECT listId, formId, name, config FROM `{args.table}` ORDER BY listId"
            )
            rows = cur.fetchall()
    finally:
        conn.close()

    out_path = args.out or os.path.join(
        os.path.dirname(os.path.abspath(__file__)), "output",
        f"legacy_xlist_{datetime.now().strftime('%Y%m%d%H%M%S')}.jsonl")
    os.makedirs(os.path.dirname(out_path), exist_ok=True)

    n = 0
    with open(out_path, "w", encoding="utf-8") as f:
        for r in rows:
            rec = {
                "legacyListId": r.get("listId"),
                "legacyFormId": r.get("formId"),
                "listName": r.get("name"),
                "configJson": r.get("config"),
                "exportedAt": datetime.now().isoformat(timespec="seconds"),
            }
            f.write(json.dumps(rec, ensure_ascii=False) + "\n")
            n += 1
    print(f"[OK] 导出 {n} 条 cmpp_listConfig -> {out_path}")
    print("提示: configJson 原样保留, 导入器不编造缺失字段; 旧 serverInject/按钮脚本随 JSON 迁移。")


if __name__ == "__main__":
    main()
