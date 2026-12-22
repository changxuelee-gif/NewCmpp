#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段 9b-4 旧 CMPP 数据订阅子域【只读】导出器
================================================
旧库(生产只读 RDS fmdb):
  - cmpp_source            数据源(旧实测 0 行): id/name/formId/fieldList/nodeid/des
  - cmpp_source_subscribe  订阅(旧实测 0 行): id/name/sourceId/callBackUrl/method/
                                              fieldList/subscribeDate(秒)/lastPushDate(秒)/status/creator

旧代码: com.ifeng.cmpp.action.source.SourceAction + source.SubscribeService/Handler/DataReplay
新库表: sub_source / sub_subscription (雪花主键 + old_id 幂等)

说明: 旧库两表当前为空壳, 本脚本仍保留完整只读导出链路, 未来若旧库补录数据可直接重跑;
      仅执行 SELECT/SHOW, 绝不写旧库。
开发者: licx 2026-12 全新重构
"""
import argparse
import datetime
import json
import os

import pymysql

# 旧生产库只读连接(口令曾明文, 建议轮换; 仅 SELECT)
DEFAULT_DB = dict(
    host="rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com",
    port=3306,
    user="<LEGACY_DB_USER>",
    password="CHANGE_ME_LEGACY_DB_PASSWORD",
    database="fmdb",
    charset="utf8mb4",
    connect_timeout=10,
    read_timeout=60,
)


def _json_default(o):
    if isinstance(o, (datetime.datetime, datetime.date)):
        return o.isoformat(sep=" ", timespec="seconds")
    if isinstance(o, bytes):
        return o.decode("utf-8", errors="replace")
    return str(o)


def export(out_dir: str, db: dict) -> str:
    conn = pymysql.connect(**db)
    try:
        with conn.cursor(pymysql.cursors.DictCursor) as cur:
            # 表存在性核对(只读 SHOW)
            cur.execute("SHOW TABLES LIKE 'cmpp_source'")
            has_source = cur.fetchone() is not None
            cur.execute("SHOW TABLES LIKE 'cmpp_source_subscribe'")
            has_sub = cur.fetchone() is not None

            sources = []
            subscriptions = []
            if has_source:
                cur.execute("SELECT * FROM cmpp_source ORDER BY id")
                sources = cur.fetchall()
            if has_sub:
                cur.execute("SELECT * FROM cmpp_source_subscribe ORDER BY id")
                subscriptions = cur.fetchall()
    finally:
        conn.close()

    payload = {
        "module": "subscription",
        "stage": "9b-4",
        "exportedAt": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "legacyDatabase": "fmdb",
        "sourceTable": "cmpp_source",
        "subscriptionTable": "cmpp_source_subscribe",
        "sourceCount": len(sources),
        "subscriptionCount": len(subscriptions),
        "sources": sources,
        "subscriptions": subscriptions,
        "note": "旧库两表实测为空壳; 订阅脚本正文旧系统存 ScriptService(type=subscribe), 不在本表, 导入时 scriptContent 留空。",
    }

    os.makedirs(out_dir, exist_ok=True)
    ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(out_dir, f"legacy_subscription_export_{ts}.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2, default=_json_default)

    print(f"[export] cmpp_source={len(sources)} cmpp_source_subscribe={len(subscriptions)}")
    print(f"[export] 输出: {out_path}")
    return out_path


def main():
    ap = argparse.ArgumentParser(description="旧 CMPP 数据订阅子域只读导出(阶段9b-4)")
    ap.add_argument("--out-dir", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "output"))
    ap.add_argument("--host", default=DEFAULT_DB["host"])
    ap.add_argument("--port", type=int, default=DEFAULT_DB["port"])
    ap.add_argument("--user", default=DEFAULT_DB["user"])
    ap.add_argument("--password", default=DEFAULT_DB["password"])
    ap.add_argument("--database", default=DEFAULT_DB["database"])
    args = ap.parse_args()

    db = dict(host=args.host, port=args.port, user=args.user, password=args.password,
              database=args.database, charset="utf8mb4", connect_timeout=10, read_timeout=60)
    export(args.out_dir, db)


if __name__ == "__main__":
    main()
