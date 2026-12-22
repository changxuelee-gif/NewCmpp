#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-3 旧 CMPP 开放接口幂等导入器
流程: 登录本地后端 -> 拉节点列表建 oldNodeId->newNodeId 映射 -> 读最新导出 JSON
      -> 字段转换(createdate 秒级时间戳转 LocalDateTime 字符串) -> POST /api/v1/open/interfaces/import
幂等: 后端按 old_id upsert, 可重复执行(第二次 updated=total, created=0)。
开发者: licx 2026-12 全新重构
"""
import json
import os
import glob
import datetime
import urllib.request
import urllib.error

BASE = "http://127.0.0.1:8080/api/v1"
HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, "output")
os.makedirs(OUT_DIR, exist_ok=True)


def opener():
    # 绕过本机代理, 避免 localhost 走代理失败
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))


def http(method, path, payload=None, token=None):
    data = None
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with opener().open(req, timeout=120) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        err_body = e.read().decode("utf-8", "ignore")
        raise SystemExit(f"HTTP {e.code} {method} {path} 响应: {err_body[:800]}")


def ts_to_str(v):
    """旧 createdate 为 10 位秒级时间戳, 转本地时区字符串(后端 LocalDateTime 空格格式)。"""
    if v is None or v == "":
        return None
    try:
        return datetime.datetime.fromtimestamp(int(v)).strftime("%Y-%m-%d %H:%M:%S")
    except Exception:
        return None


def main():
    # 1. 登录
    login = http("POST", "/auth/login", {
        "username": "admin", "password": "Admin@123", "captchaCode": "0000"
    })
    if login.get("code") != 0:
        raise SystemExit(f"登录失败: {login}")
    token = login["data"]["tokenValue"]
    print("login ok, token=", token[:8])

    # 2. 节点映射 old nodeCode -> 新 sys_node.id
    nodes_resp = http("GET", "/system/nodes/list", token=token)
    nodes = nodes_resp.get("data") or []
    node_map = {str(n.get("nodeCode")): n.get("id") for n in nodes if n.get("nodeCode") is not None}
    print(f"nodes={len(nodes)}, mapping={len(node_map)}")

    # 3. 读最新导出
    files = sorted(glob.glob(os.path.join(OUT_DIR, "legacy_interface_export_*.json")))
    if not files:
        raise SystemExit("未找到导出文件, 请先运行 export_legacy_interface.py")
    with open(files[-1], "r", encoding="utf-8") as f:
        export = json.load(f)
    raw_list = export.get("interfaces") or []
    print(f"export file={os.path.basename(files[-1])} count={len(raw_list)}")

    # 4. 字段转换
    interfaces = []
    for it in raw_list:
        old_node = it.get("nodeid")
        interfaces.append({
            "oldId": it.get("id"),
            "name": it.get("name"),
            "creator": it.get("creator"),
            "paramsJson": it.get("params"),          # 旧 params 即 JSON 字符串, 原样透传
            "description": it.get("description"),
            "reqLogin": it.get("reqlogin") if it.get("reqlogin") is not None else 0,
            "oldNodeId": old_node,
            "nodeId": node_map.get(str(old_node)),
            "createTime": ts_to_str(it.get("createdate")),
            "source": "legacy",
        })

    # 5. 幂等导入
    result = http("POST", "/open/interfaces/import", {"interfaces": interfaces}, token=token)
    if result.get("code") != 0:
        raise SystemExit(f"导入失败: {result}")
    data = result.get("data") or {}
    print("import result:", json.dumps(data, ensure_ascii=False))

    out_path = os.path.join(OUT_DIR, f"import_interface_result_{datetime.datetime.now().strftime('%Y%m%d%H%M%S')}.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"exportFile": os.path.basename(files[-1]), "result": data}, f, ensure_ascii=False, indent=2)
    print("saved ->", out_path)


if __name__ == "__main__":
    main()
