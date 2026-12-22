#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 旧工作流导入器（阶段6 配套）
================================================================
开发者: licx 2026-12 全新重构

读取 export_legacy_wf.py 产出的 legacy_wf_export_*.json, 登录新系统后:
  1) cmpp_wf_process_def -> POST /api/v1/workflow/definitions/import-legacy
     - 归档到 wf_legacy_process_def; --deploy 时附带 migration/workflow/output/bpmn/migrated_wf_<id>.bpmn20.xml
       部署到 Flowable 并写 wf_process_ext(source=legacy)。
  2) cmpp_task           -> POST /workflow/legacy/schedule-tasks/import (wf_legacy_schedule_task)
  3) cmpp_systask        -> POST /workflow/legacy/system-tasks/import  (wf_legacy_system_task)
  4) cmpp_wf_activity_def / cmpp_wf_plugin_def / cmpp_wf_plugin_status / cmpp_wf_process_context
                         -> POST /workflow/legacy/archives/import (wf_legacy_archive 通用 JSON 归档)

幂等: 后端按旧主键 unique  upsert, 可重复执行; 已部署流程定义默认跳过重复部署。

用法:
  python3 import_legacy_wf.py --file output/legacy_wf_export_xxx.json \
      --api-base http://127.0.0.1:8080/api/v1 --login admin --password Admin@123
  # 同时部署 12 套迁移 BPMN(条件为占位, 生产需人工映射):
  python3 import_legacy_wf.py --file ... --deploy --bpmn-dir output/bpmn
  # 仅演练不写入: --dry-run ; 仅指定旧流程 id: --only-defs 2,5,6,8,9,12
"""
import argparse
import json
import os
import time
import urllib.request

BATCH = 100


def http(method, url, token=None, body=None, timeout=180):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))  # 绕过系统代理
    with opener.open(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def login(base, user, pwd):
    res = http("POST", base + "/auth/login", body={"username": user, "password": pwd, "captchaCode": "0000"})
    return res["data"]["tokenValue"]


def chunks(seq, n):
    for i in range(0, len(seq), n):
        yield seq[i:i + n]


def pick(row, *keys):
    for k in keys:
        if k in row and row[k] is not None:
            return row[k]
    return None


def map_def(row, bpmn_dir, deploy):
    lid = row["id"]
    item = {
        "legacyId": lid,
        "processName": pick(row, "processName"),
        "processTitle": pick(row, "processTitle"),
        "processDesc": pick(row, "processDesc"),
        "creator": pick(row, "creator"),
        "createTime": pick(row, "createTime"),
        "recentModifyTime": pick(row, "recentModifyTime"),
        "nodeId": pick(row, "nodeId"),
        "status": pick(row, "status"),
        "authPath": pick(row, "authPath"),
        "rawJson": pick(row, "processDefInfo"),
        "migratedKey": f"migrated_wf_{lid}",
    }
    if deploy and bpmn_dir:
        p = os.path.join(bpmn_dir, f"migrated_wf_{lid}.bpmn20.xml")
        if os.path.exists(p):
            with open(p, encoding="utf-8") as f:
                item["bpmnXml"] = f.read()
    return item


def map_schedule(row):
    return {
        "legacyId": row["id"],
        "taskName": pick(row, "taskName"),
        "taskGroup": pick(row, "taskGroup"),
        "startTime": pick(row, "startTime"),
        "endTime": pick(row, "endTime"),
        "nextFireTime": pick(row, "nextFireTime"),
        "repeatCount": pick(row, "repeatCount"),
        "runCount": pick(row, "runCount"),
        "repeatInterval": pick(row, "repeatInterval"),
        "exp": pick(row, "exp"),
        "status": pick(row, "status"),
        "script": pick(row, "script"),
        "type": pick(row, "type"),
        "nodeId": pick(row, "nodeId"),
        "creator": pick(row, "creator"),
        "lastModifyTime": pick(row, "lastModifyTime"),
    }


def map_system(row):
    return {
        "legacyId": row["id"],
        "taskName": pick(row, "taskName"),
        "data": pick(row, "data"),
        "action": pick(row, "action"),
        "status": pick(row, "status"),
        "remark": pick(row, "remark"),
        "createTime": pick(row, "createTime"),
        "startTime": pick(row, "startTime"),
        "endTime": pick(row, "endTime"),
        "creator": pick(row, "creator"),
        "formId": pick(row, "formId"),
    }


def map_archive(table, row):
    legacy_id = row.get("id") or row.get("pluginStatusId") or row.get("activityId")
    return {
        "legacyTable": table,
        "legacyId": str(legacy_id),
        "payloadJson": json.dumps(row, ensure_ascii=False, default=str),
    }


def post_batched(base, token, path, items, label, dry_run):
    if not items:
        print(f"  [{label}] 0 条, 跳过")
        return {"total": 0}
    if dry_run:
        print(f"  [{label}] DRY-RUN {len(items)} 条, 不写入")
        return {"total": len(items), "dryRun": True}
    agg = {"total": len(items), "created": 0, "updated": 0, "deployed": 0, "skipped": 0, "failed": []}
    for batch in chunks(items, BATCH):
        res = http("POST", base + path, token=token, body={"items": batch})
        data = res.get("data") or {}
        for k in ("created", "updated", "deployed", "skipped"):
            agg[k] += int(data.get(k, 0) or 0)
        agg["failed"].extend(data.get("failed") or [])
    print(f"  [{label}] total={agg['total']} created={agg['created']} updated={agg['updated']} "
          f"deployed={agg['deployed']} skipped={agg['skipped']} failed={len(agg['failed'])}")
    return agg


def main():
    ap = argparse.ArgumentParser(description="导入旧 CMPP 工作流到新系统(阶段6)")
    ap.add_argument("--file", required=True, help="export_legacy_wf.py 产出的 JSON")
    ap.add_argument("--api-base", default="http://127.0.0.1:8080/api/v1")
    ap.add_argument("--login", default="admin")
    ap.add_argument("--password", default="Admin@123")
    ap.add_argument("--deploy", action="store_true", help="同时部署迁移 BPMN 到 Flowable")
    ap.add_argument("--bpmn-dir", default="output/bpmn")
    ap.add_argument("--only-defs", default="", help="仅导入指定旧流程 id, 逗号分隔")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--out-dir", default="output")
    args = ap.parse_args()

    with open(args.file, encoding="utf-8") as f:
        export = json.load(f)
    tables = export.get("tables", {})
    only = {int(x) for x in args.only_defs.split(",") if x.strip().isdigit()}

    print(f"登录 {args.api_base} ...")
    token = login(args.api_base, args.login, args.password)
    print("登录成功")

    # 1) 流程定义
    def_rows = tables.get("cmpp_wf_process_def", [])
    if only:
        def_rows = [r for r in def_rows if r.get("id") in only]
    def_items = [map_def(r, args.bpmn_dir, args.deploy) for r in def_rows]
    def_result = post_batched(args.api_base, token, "/workflow/definitions/import-legacy",
                              def_items, "流程定义归档", args.dry_run)
    # deploy 标志通过 query 无法在 post_batched 传, 这里单独处理: 后端从 body.deploy 读取
    # 为简化, 若 --deploy, 重新以 body.deploy=true 调用(上面 post_batched 未带 deploy)。
    # 因此改为: 直接在 post_batched 之外, 下面统一带 deploy 重发(仅当 deploy 且非 dry)。
    if args.deploy and not args.dry_run and def_items:
        # 上面的调用 deploy=false 仅归档; 这里带 deploy=true 再调一次(已部署幂等跳过)
        for batch in chunks(def_items, BATCH):
            res = http("POST", args.api_base + "/workflow/definitions/import-legacy",
                       token=token, body={"deploy": True, "items": batch})
            data = res.get("data") or {}
            def_result["deployed"] = def_result.get("deployed", 0) + int(data.get("deployed", 0) or 0)
            def_result["skipped"] = def_result.get("skipped", 0) + int(data.get("skipped", 0) or 0)
        print(f"  [流程定义部署] deployed={def_result['deployed']} skipped={def_result['skipped']}")

    # 2) 定时调度任务
    sched_items = [map_schedule(r) for r in tables.get("cmpp_task", [])]
    sched_result = post_batched(args.api_base, token, "/workflow/legacy/schedule-tasks/import",
                               sched_items, "定时调度任务", args.dry_run)

    # 3) 后台异步任务
    sys_items = [map_system(r) for r in tables.get("cmpp_systask", [])]
    sys_result = post_batched(args.api_base, token, "/workflow/legacy/system-tasks/import",
                             sys_items, "后台异步任务", args.dry_run)

    # 4) 附属表通用归档
    arc_items = []
    for table in ("cmpp_wf_activity_def", "cmpp_wf_plugin_def",
                  "cmpp_wf_plugin_status", "cmpp_wf_process_context"):
        for r in tables.get(table, []):
            arc_items.append(map_archive(table, r))
    arc_result = post_batched(args.api_base, token, "/workflow/legacy/archives/import",
                             arc_items, "附属表JSON归档", args.dry_run)

    summary = {
        "importTime": time.strftime("%Y-%m-%d %H:%M:%S"),
        "sourceFile": args.file, "deploy": args.deploy, "dryRun": args.dry_run,
        "processDefs": def_result, "scheduleTasks": sched_result,
        "systemTasks": sys_result, "archives": arc_result,
    }
    os.makedirs(args.out_dir, exist_ok=True)
    out = os.path.join(args.out_dir, f"import_legacy_wf_result_{time.strftime('%Y%m%d%H%M%S')}.json")
    with open(out, "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    print(f"RESULT -> {out}")


if __name__ == "__main__":
    main()
