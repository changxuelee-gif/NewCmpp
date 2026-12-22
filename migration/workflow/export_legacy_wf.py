#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 旧工作流全量只读导出器（阶段6 配套）
================================================================
开发者: licx 2026-12 全新重构

职责:
  只读连接旧生产库 fmdb, 导出旧自研工作流相关表到 JSON, 供 import_legacy_wf.py 导入新系统:
    - cmpp_wf_process_def      12 套自研图形流程定义(processDefInfo 画布 JSON)
    - cmpp_wf_activity_def     61 个活动/节点定义
    - cmpp_wf_plugin_def       155 个节点插件(邮件/RTX/短信/脚本/子流程/条件/异常)
    - cmpp_wf_plugin_status    插件执行状态(旧库 0 行)
    - cmpp_wf_process_context  流程实例上下文(旧库 0 行, 证明无在途审批实例)
    - cmpp_task                477 条定时调度任务(Quartz 风格, 非审批实例)
    - cmpp_systask             807 条后台异步任务执行历史
  注: cmpp_node(11 节点环境配置) 划归阶段9/10 节点环境迁移, 本脚本默认不导。

安全红线: 仅 SELECT, 绝不写旧库、绝不 DDL。

用法:
  python3 export_legacy_wf.py --host rm-xxx --user <LEGACY_DB_USER> --password '***' --db fmdb --out-dir output
输出:
  output/legacy_wf_export_<ts>.json   合并文件 {exportTime, source, tables:{...}}
"""
import argparse
import json
import os
from datetime import datetime, date

import pymysql

# 导出表清单(顺序即导入顺序)
EXPORT_TABLES = [
    "cmpp_wf_process_def",
    "cmpp_wf_activity_def",
    "cmpp_wf_plugin_def",
    "cmpp_wf_plugin_status",
    "cmpp_wf_process_context",
    "cmpp_task",
    "cmpp_systask",
]


def json_default(obj):
    if isinstance(obj, (datetime, date)):
        return obj.isoformat(sep=" ")
    if isinstance(obj, bytes):
        try:
            return obj.decode("utf-8")
        except UnicodeDecodeError:
            return obj.hex()
    return str(obj)


def main():
    ap = argparse.ArgumentParser(description="只读导出旧 CMPP 工作流相关表")
    ap.add_argument("--host", required=True)
    ap.add_argument("--port", type=int, default=3306)
    ap.add_argument("--user", required=True)
    ap.add_argument("--password", required=True)
    ap.add_argument("--db", default="fmdb")
    ap.add_argument("--out-dir", default="output")
    args = ap.parse_args()

    os.makedirs(args.out_dir, exist_ok=True)
    conn = pymysql.connect(
        host=args.host, port=args.port, user=args.user, password=args.password,
        database=args.db, charset="utf8mb4", connect_timeout=15, read_timeout=120,
    )
    cur = conn.cursor(pymysql.cursors.DictCursor)
    result = {"exportTime": datetime.now().isoformat(sep=" "),
              "source": f"{args.host}:{args.port}/{args.db}", "tables": {}}

    for table in EXPORT_TABLES:
        try:
            cur.execute(f"SELECT * FROM `{table}`")
            rows = cur.fetchall()
            result["tables"][table] = rows
            print(f"  {table:28s} {len(rows):>5d} rows")
        except Exception as e:
            # 表不存在等情况不阻断其余表
            print(f"  [WARN] {table} 导出失败: {e}")
            result["tables"][table] = []

    conn.close()

    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(args.out_dir, f"legacy_wf_export_{ts}.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, default=json_default, indent=2)
    print(f"EXPORT -> {out_path}")
    print(f"合计 {sum(len(v) for v in result['tables'].values())} 行")


if __name__ == "__main__":
    main()
