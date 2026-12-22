#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 旧表单定义导入器（阶段5）
================================================================
开发者: licx 2026-12 全新重构

读取 export_legacy_forms.py 导出的 output/legacy_forms.json,
映射为后端 POST /api/v1/forms/import/legacy 入参并批量导入。
后端按 formCode(=旧 formId) 幂等: 首次 created, 再次 updated。

用法:
  python3 import_legacy_forms.py --file output/legacy_forms.json \
    --api-base http://127.0.0.1:8080 --login admin --password 'Admin@123'
  # 或直接传 token
  python3 import_legacy_forms.py --file output/legacy_forms.json --token <BearerToken>
"""
import argparse
import json
import os
import time
import urllib.request
import urllib.error


def http_post(base, path, payload, token=None, login=None, password=None):
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    headers = {"Content-Type": "application/json"}
    if not token and login and password:
        body = json.dumps({"username": login, "password": password,
                           "captchaCode": "0000"}).encode("utf-8")
        req = urllib.request.Request(base + "/api/v1/auth/login", data=body,
                                      headers=headers, method="POST")
        with opener.open(req, timeout=30) as resp:
            token = json.loads(resp.read().decode("utf-8"))["data"]["tokenValue"]
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(base + path, data=data, headers=headers, method="POST")
    try:
        with opener.open(req, timeout=180) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raise RuntimeError("HTTP %s: %s" % (e.code, e.read().decode("utf-8", "ignore")[:800]))


def main():
    ap = argparse.ArgumentParser(description="导入旧 CMPP 表单定义到新系统")
    ap.add_argument("--file", default="output/legacy_forms.json")
    ap.add_argument("--api-base", default="http://127.0.0.1:8080")
    ap.add_argument("--token", default="")
    ap.add_argument("--login", default="admin")
    ap.add_argument("--password", default="Admin@123")
    ap.add_argument("--out-dir", default="output")
    args = ap.parse_args()

    with open(args.file, "r", encoding="utf-8") as fp:
        parsed = json.load(fp)
    raw_forms = parsed if isinstance(parsed, list) else parsed.get("forms", [])
    if not raw_forms:
        print("[WARN] 文件中无表单定义")
        return

    # 映射导出器产物 -> 后端 import/legacy 入参
    forms = []
    for x in raw_forms:
        cfg = x.get("config")
        forms.append({
            "formCode": str(x.get("formId")),
            "formName": x.get("formName") or x.get("name") or ("表单_%s" % x.get("formId")),
            "tableName": x.get("tableName") or ("frm_%s" % x.get("formId")),
            "nodeId": x.get("nodeId") if x.get("nodeId") is not None else x.get("nodeid"),
            "legacyConfig": cfg if isinstance(cfg, str) else json.dumps(cfg if cfg is not None else {}, ensure_ascii=False),
        })

    print("[INFO] 待导入 %d 套表单定义, 调用 /forms/import/legacy ..." % len(forms))
    resp = http_post(args.api_base, "/api/v1/forms/import/legacy", {"forms": forms},
                     token=args.token or None, login=args.login, password=args.password)
    if resp.get("code") != 0:
        print("[ERROR] 导入失败: %s" % resp.get("message"))
        raise SystemExit(1)

    results = resp.get("data") or []
    created = [r for r in results if r.get("action") == "created"]
    updated = [r for r in results if r.get("action") == "updated"]
    failed = [r for r in results if r.get("action") == "failed"]
    print("[OK] created=%d updated=%d failed=%d" % (len(created), len(updated), len(failed)))
    for r in failed[:20]:
        print("  [FAIL] %s: %s" % (r.get("formCode"), r.get("error")))

    os.makedirs(args.out_dir, exist_ok=True)
    out = os.path.join(args.out_dir, "import_result_%s.json" % time.strftime("%Y%m%d%H%M%S"))
    with open(out, "w", encoding="utf-8") as fp:
        json.dump({"total": len(results), "created": len(created), "updated": len(updated),
                   "failed": len(failed), "results": results}, fp, ensure_ascii=False, indent=2)
    print("[OK] 明细已写出: %s" % out)


if __name__ == "__main__":
    main()
