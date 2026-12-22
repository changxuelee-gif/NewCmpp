#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-2 旧 CMPP 资源库导出器(只读 RDS, 严禁写旧库)
来源表: cmpp_resource_folder(217) / cmpp_resource_file(620)
开发者: licx 2026-12 全新重构
输出: migration/resource/output/legacy_resource_export_<ts>.json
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
        cur.execute("SELECT * FROM cmpp_resource_folder ORDER BY folderID")
        folders = cur.fetchall()
        cur.execute("SELECT * FROM cmpp_resource_file ORDER BY fileID")
        files = cur.fetchall()
    finally:
        conn.close()

    ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(OUT_DIR, f"legacy_resource_export_{ts}.json")
    payload = {
        "exportTime": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "source": "fmdb.cmpp_resource_folder / cmpp_resource_file",
        "folderCount": len(folders),
        "fileCount": len(files),
        "folders": folders,
        "files": files,
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2, default=json_default)
    print(f"folders={len(folders)} files={len(files)} -> {out_path}")


if __name__ == "__main__":
    main()
