#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
旧 CMPP 动态发布页面导出器(阶段8)
================================
开发者: licx 2026-12 全新重构

只读连接旧生产库 fmdb(红线: 仅 SELECT, 不做任何写/DDL), 合并导出两张旧页面表:
  - cmpp_dynamicpage  (v1, 约 1197 行): 旧动态前端页面/接口定义, 字段 id/name/url/nodeId/description/params
  - cmpp_dynamic2page (v2, 约 114 行) : DynPlus 页面, 额外 domain/dataExpression/status/cache_timeout/statisticsUrl

导出为统一 items JSON, 供 import_legacy_dynamic_pages.py 幂等导入新库 page_def。
旧表 author/updater/createDateTime/modifyDateTime 作为溯源字段保留在导出 JSON(新表不存审计人, 但不丢信息)。

用法:
  python3 export_legacy_dynamic_pages.py
输出:
  migration/publish/output/legacy_dynamic_pages_export_<yyyyMMddHHmmss>.json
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


def _s(v):
    """统一转字符串, None 保留 None。"""
    return None if v is None else str(v)


def export_table(cur, table, source, extra_fields):
    """读取一张旧页面表并映射为统一 item。"""
    cur.execute(f"SELECT * FROM {table}")
    rows = cur.fetchall()
    items = []
    for r in rows:
        item = {
            "source": source,
            "legacyId": _s(r.get("id")),
            "nodeId": r.get("nodeId"),
            "pageName": r.get("name"),
            "pageUrl": r.get("url"),
            "description": r.get("description"),
            # 旧 params 本身就是 JSON 数组字符串, 原样保留到 paramsJson
            "paramsJson": r.get("params"),
            # v2 专有字段(v1 表无这些列, .get 安全返回 None)
            "domain": r.get("domain"),
            "dataExpression": r.get("dataExpression"),
            "cacheSeconds": r.get("cache_timeout"),
            "status": r.get("status"),
            "statisticsUrl": r.get("statisticsUrl"),
            # 溯源审计字段(新表不入库, 仅随导出文件留存)
            "author": r.get("author"),
            "updater": r.get("updater"),
            "createDateTime": _s(r.get("createDateTime")),
            "modifyDateTime": _s(r.get("modifyDateTime")),
        }
        # v1 表没有 domain/dataExpression 等列, 统一补 None 已由 .get 完成
        items.append(item)
    print(f"[export] {table}: {len(items)} 行 -> source={source}")
    return items


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**OLD_DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)
        v1 = export_table(cur, "cmpp_dynamicpage", "legacy_v1", None)
        v2 = export_table(cur, "cmpp_dynamic2page", "legacy_v2", None)
        items = v1 + v2
    finally:
        conn.close()

    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(OUT_DIR, f"legacy_dynamic_pages_export_{ts}.json")
    payload = {
        "exportTime": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "sourceDb": "fmdb@rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com:3306",
        "tables": ["cmpp_dynamicpage", "cmpp_dynamic2page"],
        "counts": {"legacy_v1": len(v1), "legacy_v2": len(v2), "total": len(items)},
        "items": items,
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)
    print(f"[export] 合计 {len(items)} 条, 已写出: {out_path}")
    print(f"[export] 文件大小: {os.path.getsize(out_path)} bytes")
    return out_path


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print(f"[export][ERROR] {type(e).__name__}: {e}", file=sys.stderr)
        sys.exit(1)
