#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9a 监控指标导入器: 导出 JSON -> 本地后端 POST /api/v1/schedule/metrics/import (幂等)。
开发者: licx 2026-12
按 legacyId 幂等(后端已实现), 分批 500 条; 输出导入结果 JSON 到 output/。
"""
import json
import os
import glob
import sys
import datetime
import urllib.request

BASE_URL = 'http://127.0.0.1:8080/api/v1'
BATCH = 500
HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, 'output')
os.makedirs(OUT_DIR, exist_ok=True)


def http_opener():
    # 绕过本机代理, 直连本地后端
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))


def post(path, payload, token=None):
    data = json.dumps(payload, ensure_ascii=False).encode('utf-8')
    req = urllib.request.Request(BASE_URL + path, data=data, method='POST')
    req.add_header('Content-Type', 'application/json;charset=utf-8')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    with http_opener().open(req, timeout=180) as resp:
        return json.loads(resp.read().decode('utf-8'))


def login():
    r = post('/auth/login', {"username": "admin", "password": "Admin@123", "captchaCode": "0000"})
    if r.get('code') != 0:
        raise RuntimeError(f"登录失败: {r}")
    return r['data']['tokenValue']


def main():
    files = sorted(glob.glob(os.path.join(OUT_DIR, 'legacy_monitor_export_*.json')))
    if not files:
        print("[import] 未找到导出文件, 请先运行 export_legacy_monitor.py")
        sys.exit(1)
    src = files[-1]
    print(f"[import] 使用导出文件: {src}")
    items = json.load(open(src, encoding='utf-8'))['items']
    print(f"[import] 待导入 {len(items)} 条")

    token = login()
    agg = {"total": 0, "created": 0, "updated": 0, "failed": 0, "errors": []}
    for i in range(0, len(items), BATCH):
        chunk = items[i:i + BATCH]
        r = post('/schedule/metrics/import', {"items": chunk}, token)
        if r.get('code') != 0:
            print(f"  batch {i // BATCH + 1} 接口错误: {r}")
            agg['failed'] += len(chunk)
            continue
        d = r.get('data') or {}
        for k in ('total', 'created', 'updated', 'failed'):
            agg[k] += int(d.get(k, 0) or 0)
        agg['errors'].extend(d.get('errors', []) or [])
        print(f"  batch {i // BATCH + 1}/{(len(items) + BATCH - 1) // BATCH}: {d}")

    ts = datetime.datetime.now().strftime('%Y%m%d%H%M%S')
    out_path = os.path.join(OUT_DIR, f"import_monitor_result_{ts}.json")
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump({"source": os.path.basename(src), "result": agg, "time": ts},
                  f, ensure_ascii=False, indent=2)
    print(f"[import] 完成: {agg}")
    print(f"[import] 结果文件: {out_path}")


if __name__ == '__main__':
    main()
