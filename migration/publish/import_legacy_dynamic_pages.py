#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
旧动态发布页面导入器(阶段8)
==========================
开发者: licx 2026-12 全新重构

读取 export_legacy_dynamic_pages.py 产出的 JSON, 登录本地新后端后分批调用
POST /api/v1/publish/pages/import-legacy, 幂等写入 page_def(按 source+legacy_id 去重)。
重复执行安全: 已存在的旧页面走 update, 不会产生重复行。

用法:
  python3 import_legacy_dynamic_pages.py [导出JSON路径] [--batch 200]
输出:
  migration/publish/output/import_legacy_dynamic_pages_result_<yyyyMMddHHmmss>.json
"""
import json
import os
import sys
import glob
import time
import urllib.request

BASE_URL = "http://127.0.0.1:8080"
USERNAME = "admin"
PASSWORD = "Admin@123"
BATCH_SIZE = 200


def build_opener():
    # 禁用系统代理, 避免 localhost 走代理导致连接失败
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))


def http_post(url, obj, token=None, timeout=120):
    data = json.dumps(obj, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(BASE_URL + url, data=data, method="POST")
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with build_opener().open(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def login():
    r = http_post("/api/v1/auth/login",
                  {"username": USERNAME, "password": PASSWORD, "captchaCode": "0000"})
    if r.get("code") != 0:
        raise RuntimeError(f"登录失败: {r}")
    return r["data"]["tokenValue"]


def latest_export():
    out_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")
    files = sorted(glob.glob(os.path.join(out_dir, "legacy_dynamic_pages_export_*.json")))
    if not files:
        raise SystemExit("未找到导出文件, 请先运行 export_legacy_dynamic_pages.py")
    return files[-1]


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    batch = BATCH_SIZE
    if "--batch" in sys.argv:
        batch = int(sys.argv[sys.argv.index("--batch") + 1])
    export_path = args[0] if args else latest_export()

    with open(export_path, "r", encoding="utf-8") as f:
        payload = json.load(f)
    items = payload.get("items", [])
    print(f"[import] 读取 {export_path}, items={len(items)}")

    token = login()
    print("[import] 登录成功, 开始分批导入(幂等)")

    created = updated = failed = 0
    all_errors = []
    batches = (len(items) + batch - 1) // batch
    for bi, i in enumerate(range(0, len(items), batch), start=1):
        chunk = items[i:i + batch]
        try:
            r = http_post("/api/v1/publish/pages/import-legacy", {"items": chunk}, token)
            d = r.get("data") or {}
            created += int(d.get("created", 0))
            updated += int(d.get("updated", 0))
            failed += int(d.get("failed", 0))
            all_errors.extend(d.get("errors", []) or [])
            print(f"[import] 批次 {bi}/{batches}: created={d.get('created')} updated={d.get('updated')} failed={d.get('failed')}")
        except Exception as e:
            failed += len(chunk)
            all_errors.append(f"批次 {bi} 请求异常: {type(e).__name__}: {e}")
            print(f"[import][ERROR] 批次 {bi} 失败: {e}")

    result = {
        "importTime": time.strftime("%Y-%m-%d %H:%M:%S"),
        "sourceFile": os.path.basename(export_path),
        "total": len(items),
        "created": created,
        "updated": updated,
        "failed": failed,
        "errors": all_errors[:50],
    }
    out_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")
    os.makedirs(out_dir, exist_ok=True)
    out_path = os.path.join(out_dir, f"import_legacy_dynamic_pages_result_{time.strftime('%Y%m%d%H%M%S')}.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    print(f"[import] 完成: {result}")
    print(f"[import] 结果文件: {out_path}")
    if failed:
        sys.exit(2)


if __name__ == "__main__":
    main()
