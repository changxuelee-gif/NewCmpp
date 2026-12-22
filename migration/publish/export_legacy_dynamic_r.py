#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
旧 CMPP 动态发布数据池绑定关系表导出器(阶段 10b)
================================================
开发者: licx 2026-12 全新重构

只读连接旧生产库 fmdb(红线: 仅 SELECT), 导出 cmpp_dynamic_r(实测 56487 行, 仅 dynId/id/type 三列)。
语义(见旧 cmpp_web/src/main/resources/config/list.json):
  - type='table': r.id 关联 cmpp_formConfig.formId  (动态表单数据池)
  - type='page' : r.id 关联 cmpp_dynamicPage.id     (动态页面数据池)
该表是"动态发布数据池绑定关系", 不含渲染内容; 阶段 8 已用 page_def.data_script_id + Rhino 沙箱
重建数据池装配, 故本阶段只做只读归档(JSONL)与关联完整性台账, 不导入新运行时表。

用法:
  python3 export_legacy_dynamic_r.py
输出:
  migration/publish/output/legacy_dynamic_r_export_<yyyyMMddHHmmss>.jsonl   (每行一条)
  migration/publish/output/legacy_dynamic_r_stats_<yyyyMMddHHmmss>.json    (分类/关联统计)
"""
import json
import os
import sys
from datetime import datetime

import pymysql

OLD_DB = dict(
    host="rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com",
    port=3306, user="<LEGACY_DB_USER>", password="CHANGE_ME_LEGACY_DB_PASSWORD",
    database="fmdb", charset="utf8mb4", connect_timeout=15,
)
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")


def resolve_table(cur, candidates):
    """Linux MySQL 表名大小写可能敏感, 用 SHOW TABLES 解析真实表名。"""
    cur.execute("SHOW TABLES")
    existing = {list(r.values())[0].lower() for r in cur.fetchall()}
    for c in candidates:
        if c.lower() in existing:
            return c
    return candidates[0]


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**OLD_DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)
        form_table = resolve_table(cur, ["cmpp_formconfig", "cmpp_formConfig"])
        page_table = resolve_table(cur, ["cmpp_dynamicpage", "cmpp_dynamicPage"])

        cur.execute(f"SELECT formId FROM `{form_table}`")
        form_ids = {str(r["formId"]) for r in cur.fetchall() if r.get("formId") is not None}
        cur.execute(f"SELECT id FROM `{page_table}`")
        page_ids = {str(r["id"]) for r in cur.fetchall() if r.get("id") is not None}

        cur.execute("SELECT dynId, id, type FROM cmpp_dynamic_r")
        rows = cur.fetchall()
    finally:
        conn.close()

    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    jsonl_path = os.path.join(OUT_DIR, f"legacy_dynamic_r_export_{ts}.jsonl")
    stats_path = os.path.join(OUT_DIR, f"legacy_dynamic_r_stats_{ts}.json")

    by_type = {}
    table_matched = table_orphan = page_matched = page_orphan = other = 0
    with open(jsonl_path, "w", encoding="utf-8") as f:
        for r in rows:
            dyn_id = r.get("dynId")
            rid = r.get("id")
            typ = r.get("type")
            f.write(json.dumps({
                "dynId": None if dyn_id is None else str(dyn_id),
                "id": None if rid is None else str(rid),
                "type": typ,
            }, ensure_ascii=False) + "\n")

            t = typ if typ is not None else "(null)"
            by_type[t] = by_type.get(t, 0) + 1
            key = None if rid is None else str(rid)
            if typ == "table":
                if key in form_ids:
                    table_matched += 1
                else:
                    table_orphan += 1
            elif typ == "page":
                if key in page_ids:
                    page_matched += 1
                else:
                    page_orphan += 1
            else:
                other += 1

    stats = {
        "exportTime": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "stage": "10b-dynamic-r-ledger",
        "sourceDb": "fmdb@rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com:3306",
        "readOnly": True,
        "table": "cmpp_dynamic_r",
        "columns": ["dynId", "id", "type"],
        "total": len(rows),
        "byType": by_type,
        "referenceTables": {"formConfig": form_table, "dynamicPage": page_table},
        "referenceCounts": {"formConfig": len(form_ids), "dynamicPage": len(page_ids)},
        "referentialIntegrity": {
            "table_matched": table_matched,
            "table_orphan": table_orphan,
            "page_matched": page_matched,
            "page_orphan": page_orphan,
            "other_type": other,
        },
        "migrationNote": "关系绑定表仅归档; 阶段8 已用 page_def.data_script_id + 沙箱脚本重建数据池, 不直接导入新运行时表。",
        "jsonl": os.path.basename(jsonl_path),
    }
    with open(stats_path, "w", encoding="utf-8") as f:
        json.dump(stats, f, ensure_ascii=False, indent=2)

    print(f"[export] cmpp_dynamic_r: {len(rows)} 行 -> {os.path.basename(jsonl_path)}")
    print(f"[export] byType={by_type}")
    print(f"[export] table matched={table_matched} orphan={table_orphan}; "
          f"page matched={page_matched} orphan={page_orphan}; other={other}")
    print(f"[export] stats -> {os.path.basename(stats_path)}")
    return jsonl_path, stats_path


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print(f"[export][ERROR] {type(e).__name__}: {e}", file=sys.stderr)
        sys.exit(1)
