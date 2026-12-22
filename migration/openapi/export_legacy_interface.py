#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-3 旧 CMPP 开放接口导出器(只读 RDS, 严禁写旧库)
来源表: cmpp_interface(1010 行; 元数据; 脚本/模板正文由旧 ScriptService 存储, 不在该表)
开发者: licx 2026-12 全新重构
输出: migration/openapi/output/legacy_interface_export_<ts>.json
"""
import pymysql
import json
import datetime
import os

OLD_DB = dict(
    host="rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com",
    port=3306, user="<LEGACY_DB_USER>", password="CHANGE_ME_LEGACY_DB_PASSWORD",
    database="fmdb", charset="utf8mb4", connect_timeout=10,
)

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, "output")
os.makedirs(OUT_DIR, exist_ok=True)


def json_default(o):
    if isinstance(o, (datetime.datetime, datetime.date)):
        return o.strftime("%Y-%m-%d %H:%M:%S")
    if isinstance(o, bytes):
        return o.decode("utf-8", "ignore")
    return str(o)


def main():
    conn = pymysql.connect(**OLD_DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)
        cur.execute("SELECT * FROM cmpp_interface ORDER BY id")
        interfaces = cur.fetchall()
    finally:
        conn.close()

    ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(OUT_DIR, f"legacy_interface_export_{ts}.json")
    payload = {
        "exportTime": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "source": "fmdb.cmpp_interface",
        "count": len(interfaces),
        "interfaces": interfaces,
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2, default=json_default)
    print(f"interfaces={len(interfaces)} -> {out_path}")


if __name__ == "__main__":
    main()
