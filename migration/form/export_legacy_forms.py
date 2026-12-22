#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 旧表单配置导出器（阶段5 / frm_* 历史数据迁移配套）
================================================================
开发者: licx 2026-12 全新重构

职责:
  只读连接旧生产库 fmdb, 从系统表 cmpp_formconfig 导出全部(或指定)表单定义,
  原样保留两代历史 config JSON(A 三元组 fieldsConfig.fields=[[name,title,type],...];
  B 对象数组 fieldsConfig.fieldsConfig=[{f_name,f_title,f_type,...}]),
  输出为 JSON 文件, 供后端 POST /api/v1/forms/import/legacy 统一转换为新 Schema。

安全红线:
  本脚本只执行 SELECT / SHOW, 绝不写旧库、绝不 DDL。

用法:
  python3 export_legacy_forms.py \
    --host rm-xxx.mysql.rds.aliyuncs.com --port 3306 \
    --user <LEGACY_DB_USER> --password 'CHANGE_ME_LEGACY_DB_PASSWORD' --db fmdb \
    --out output/legacy_forms.json
  # 仅导出指定 formId(逗号分隔)
  python3 export_legacy_forms.py ... --form-ids 171,224,212
  # 只统计不导出
  python3 export_legacy_forms.py ... --stats-only

输出 JSON 结构:
  [ {"formId":"171","formName":"...","tableName":"frm_171","nodeId":19001,
     "isSysForm":0,"config": <原始 config 解析后的 JSON 对象/字符串>}, ... ]
"""
import argparse
import json
import sys
from datetime import datetime, date

import pymysql


def json_default(obj):
    """旧库字段可能含 datetime/Decimal/bytes, 统一可 JSON 序列化。"""
    if isinstance(obj, (datetime, date)):
        return obj.isoformat(sep=" ")
    if isinstance(obj, bytes):
        try:
            return obj.decode("utf-8")
        except UnicodeDecodeError:
            return obj.hex()
    return str(obj)


def parse_config(raw):
    """config 列在旧库可能是 JSON 字符串或已被 pymysql 解析为 dict; 统一返回对象。"""
    if raw is None:
        return None
    if isinstance(raw, (dict, list)):
        return raw
    text = str(raw).strip()
    if not text:
        return None
    try:
        return json.loads(text)
    except (json.JSONDecodeError, ValueError):
        # 非合法 JSON(极个别历史脏数据), 原样保留字符串, 由后端转换器兜底
        return text


def main():
    ap = argparse.ArgumentParser(description="导出旧 CMPP cmpp_formconfig 表单定义")
    ap.add_argument("--host", required=True)
    ap.add_argument("--port", type=int, default=3306)
    ap.add_argument("--user", required=True)
    ap.add_argument("--password", required=True)
    ap.add_argument("--db", default="fmdb")
    ap.add_argument("--form-ids", default="", help="逗号分隔的 formId, 缺省导出全部")
    ap.add_argument("--out", default="output/legacy_forms.json")
    ap.add_argument("--stats-only", action="store_true", help="只打印统计, 不写文件")
    args = ap.parse_args()

    conn = pymysql.connect(
        host=args.host, port=args.port, user=args.user, password=args.password,
        database=args.db, charset="utf8mb4", cursorclass=pymysql.cursors.DictCursor,
        connect_timeout=15, read_timeout=60,
    )
    try:
        with conn.cursor() as cur:
            # 先确认表存在与列结构(只读)
            cur.execute("SHOW COLUMNS FROM cmpp_formconfig")
            cols = [r["Field"] for r in cur.fetchall()]
            print("[INFO] cmpp_formconfig 列: %s" % ",".join(cols))

            sql = ("SELECT formId, name, tableName, nodeid, isSysForm, config "
                   "FROM cmpp_formconfig")
            params = []
            if args.form_ids.strip():
                ids = [x.strip() for x in args.form_ids.split(",") if x.strip()]
                sql += " WHERE formId IN (%s)" % ",".join(["%s"] * len(ids))
                params = ids
            sql += " ORDER BY formId"
            cur.execute(sql, params)
            rows = cur.fetchall()

        forms = []
        for r in rows:
            forms.append({
                "formId": str(r.get("formId")),
                "formName": r.get("name"),
                "tableName": r.get("tableName"),
                "nodeId": r.get("nodeid"),
                "isSysForm": r.get("isSysForm"),
                "config": parse_config(r.get("config")),
            })

        # 统计两代配置占比
        gen_a = gen_b = gen_empty = 0
        for f in forms:
            cfg = f["config"]
            if isinstance(cfg, dict):
                fc = cfg.get("fieldsConfig")
                if isinstance(fc, dict) and isinstance(fc.get("fields"), list):
                    gen_a += 1
                elif isinstance(fc, dict) and isinstance(fc.get("fieldsConfig"), list):
                    gen_b += 1
                else:
                    gen_empty += 1
            else:
                gen_empty += 1

        print("[INFO] 共导出 %d 套表单定义; A三元组=%d B对象数组=%d 其他/空=%d"
              % (len(forms), gen_a, gen_b, gen_empty))

        if args.stats_only:
            for f in forms[:20]:
                print("  - formId=%s name=%s table=%s" % (f["formId"], f["formName"], f["tableName"]))
            if len(forms) > 20:
                print("  ... 其余 %d 套略" % (len(forms) - 20))
            return

        import os
        os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
        with open(args.out, "w", encoding="utf-8") as fp:
            json.dump(forms, fp, ensure_ascii=False, indent=2, default=json_default)
        print("[OK] 已写出 %s (%d 套)" % (args.out, len(forms)))
    finally:
        conn.close()


if __name__ == "__main__":
    main()
