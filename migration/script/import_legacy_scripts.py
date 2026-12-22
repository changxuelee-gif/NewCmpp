#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 阶段7 旧脚本/插件导入器 (开发者: licx 2026-12)

登录新系统, 把 export_legacy_scripts.py 的产物导入:
  - cmpp_script        -> POST /api/v1/script/def/import-legacy  (source=legacy 元数据归档)
  - cmpp_wf_plugin_def -> POST /api/v1/script/plugin/legacy/import (builtin=0 旧插件配置归档)

幂等: 后端按 legacy_id upsert, 可重复执行; 每次导入结果落 output/import_legacy_scripts_result_<ts>.json。

用法:
  python3 import_legacy_scripts.py --export output/legacy_scripts_export_YYYYMMDDHHMMSS.json \
      [--base-url http://127.0.0.1:8080] [--username admin] [--password Admin@123]
"""
import argparse
import datetime
import json
import os
import urllib.error
import urllib.request


def http(method, url, token=None, body=None):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    # 显式禁用环境代理, 避免本机 HTTP_PROXY 拦截 localhost
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        with opener.open(req, timeout=120) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:800]
        raise RuntimeError(f"HTTP {e.code} {url}: {detail}")


def login(base_url, username, password):
    r = http("POST", f"{base_url}/api/v1/auth/login",
             body={"username": username, "password": password, "captchaCode": "0000"})
    return r["data"]["tokenValue"]


def main():
    ap = argparse.ArgumentParser(description="旧 CMPP 脚本/插件导入新系统")
    ap.add_argument("--export", required=True, help="export_legacy_scripts.py 产出的 JSON")
    ap.add_argument("--base-url", default="http://127.0.0.1:8080")
    ap.add_argument("--username", default="admin")
    ap.add_argument("--password", default="Admin@123")
    args = ap.parse_args()

    with open(args.export, "r", encoding="utf-8") as f:
        payload = json.load(f)

    token = login(args.base_url, args.username, args.password)
    print("[import] login ok")

    result = {"importTime": datetime.datetime.now().isoformat(timespec="seconds"), "results": {}}

    scripts = payload.get("tables", {}).get("cmpp_script", [])
    r1 = http("POST", f"{args.base_url}/api/v1/script/def/import-legacy", token, {"items": scripts})
    result["results"]["cmpp_script"] = r1.get("data")
    print("[import] cmpp_script ->", r1.get("data"))

    plugins = payload.get("tables", {}).get("cmpp_wf_plugin_def", [])
    r2 = http("POST", f"{args.base_url}/api/v1/script/plugin/legacy/import", token, {"items": plugins})
    result["results"]["cmpp_wf_plugin_def"] = r2.get("data")
    print("[import] cmpp_wf_plugin_def ->", r2.get("data"))

    out_dir = os.path.dirname(os.path.abspath(args.export))
    ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
    out_path = os.path.join(out_dir, f"import_legacy_scripts_result_{ts}.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    print(f"[import] result saved: {out_path}")


if __name__ == "__main__":
    main()
