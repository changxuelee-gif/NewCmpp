#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段 9b-4 数据订阅子域【幂等导入】器
================================================
读取 export_legacy_subscription.py 产出的 JSON, 登录本地 CMPP 重构后端,
调用 POST /api/v1/sub/sources/import 一次性导入数据源 + 订阅:
  - 数据源按 old_id 幂等 upsert, 并映射旧节点(node_code)与旧表单(form_code=旧formId);
  - 订阅按 old_id 幂等 upsert, 按 old_source_id 挂接到新数据源;
  - 重复执行 created=0/updated=N, 不产生重复数据。

用法:
  python3 import_subscription.py --file output/legacy_subscription_export_xxx.json
  python3 import_subscription.py            # 自动取 output 下最新导出
开发者: licx 2026-12 全新重构
"""
import argparse
import glob
import json
import os
import urllib.request

BASE_URL = "http://127.0.0.1:8080/api/v1"
USERNAME = "admin"
PASSWORD = "Admin@123"

# 本机直连, 禁用系统代理(避免代理拦截 127.0.0.1)
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def _request(method: str, url: str, token: str = None, body=None):
    data = None
    headers = {"Content-Type": "application/json;charset=UTF-8"}
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with _OPENER.open(req, timeout=60) as resp:
        return json.loads(resp.read().decode("utf-8"))


def login() -> str:
    res = _request("POST", f"{BASE_URL}/auth/login",
                   body={"username": USERNAME, "password": PASSWORD, "captchaCode": "0000"})
    token = (res.get("data") or {}).get("tokenValue")
    if not token:
        raise RuntimeError(f"登录失败: {res}")
    print("[import] 登录成功")
    return token


def latest_export(out_dir: str) -> str:
    files = sorted(glob.glob(os.path.join(out_dir, "legacy_subscription_export_*.json")))
    if not files:
        raise FileNotFoundError(f"未找到导出文件: {out_dir}/legacy_subscription_export_*.json")
    return files[-1]


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    ap = argparse.ArgumentParser(description="数据订阅旧库幂等导入(阶段9b-4)")
    ap.add_argument("--file", default=None, help="导出 JSON 路径, 默认取 output 最新")
    ap.add_argument("--out-dir", default=os.path.join(here, "output"))
    ap.add_argument("--base-url", default=BASE_URL)
    args = ap.parse_args()

    path = args.file or latest_export(args.out_dir)
    with open(path, "r", encoding="utf-8") as f:
        payload = json.load(f)
    print(f"[import] 读取 {path}: sources={payload.get('sourceCount')} subscriptions={payload.get('subscriptionCount')}")

    token = login()
    res = _request("POST", f"{args.base_url}/sub/sources/import", token=token, body={
        "sources": payload.get("sources", []),
        "subscriptions": payload.get("subscriptions", []),
    })
    if res.get("code") != 0:
        raise RuntimeError(f"导入接口返回异常: {res}")
    data = res.get("data") or {}
    print("[import] 数据源:", json.dumps(data.get("source", {}), ensure_ascii=False))
    print("[import] 订阅:  ", json.dumps(data.get("subscription", {}), ensure_ascii=False))

    result_path = os.path.join(args.out_dir,
                               f"import_subscription_result_{__import__('datetime').datetime.now().strftime('%Y%m%d%H%M%S')}.json")
    with open(result_path, "w", encoding="utf-8") as f:
        json.dump({"file": path, "response": data}, f, ensure_ascii=False, indent=2)
    print(f"[import] 结果已保存: {result_path}")


if __name__ == "__main__":
    main()
