#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9a 旧库监控指标导出器: 旧 fmdb.cmpp_monitor_log -> JSON。
开发者: licx 2026-12
只读旧生产库(仅 SELECT), 不做任何写/DDL 操作。
旧表字段: id / taskName(指标名) / result(数值 decimal) / issueDate(采样时间) / details。
"""
import json
import os
import datetime
import pymysql

# 旧生产库只读连接(口令曾在项目文档中明文, 建议迁移完成后轮换)
LEGACY_DB = dict(
    host='rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com', port=3306,
    user='<LEGACY_DB_USER>', password='CHANGE_ME_LEGACY_DB_PASSWORD', database='fmdb',
    charset='utf8mb4', connect_timeout=15, read_timeout=120
)
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'output')
os.makedirs(OUT_DIR, exist_ok=True)
BATCH = 1000


def main():
    conn = pymysql.connect(**LEGACY_DB)
    cur = conn.cursor(pymysql.cursors.DictCursor)
    cur.execute("SELECT COUNT(*) AS c FROM cmpp_monitor_log")
    total = cur.fetchone()['c']
    print(f"[export] cmpp_monitor_log total={total}")

    items = []
    last_id = 0
    while True:
        cur.execute(
            "SELECT id, taskName, result, issueDate, details FROM cmpp_monitor_log "
            "WHERE id > %s ORDER BY id ASC LIMIT %s", (last_id, BATCH))
        batch = cur.fetchall()
        if not batch:
            break
        for r in batch:
            issue = r['issueDate']
            items.append({
                "legacyId": str(r['id']),
                "metricName": r['taskName'],
                "metricValue": float(r['result']) if r['result'] is not None else 0.0,
                # ISO 本地时间, 便于后端 Jackson 反序列化为 LocalDateTime
                "issueDate": issue.strftime('%Y-%m-%dT%H:%M:%S') if isinstance(issue, datetime.datetime) else issue,
                "details": r['details'],
                "source": "legacy"
            })
        last_id = batch[-1]['id']
        print(f"  fetched {len(items)}/{total}")
    conn.close()

    ts = datetime.datetime.now().strftime('%Y%m%d%H%M%S')
    out_path = os.path.join(OUT_DIR, f"legacy_monitor_export_{ts}.json")
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump({"table": "cmpp_monitor_log", "total": len(items),
                   "exportTime": ts, "items": items}, f, ensure_ascii=False)
    print(f"[export] done -> {out_path} ({len(items)} rows, {os.path.getsize(out_path)} bytes)")


if __name__ == '__main__':
    main()
