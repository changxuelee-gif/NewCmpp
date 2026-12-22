#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-2 旧 CMPP 资源库导入器(幂等, 可重复执行)
读取 export_legacy_resource_*.json, 登录本地 cmpp_new, 建立旧 nodeid->新 sys_node.id 映射,
转换为后端 ResourceFolder/ResourceFile DTO, POST /api/v1/resources/import。
后端两遍法: 先文件夹(oldId 幂等 + oldParentId 挂树), 后文件(oldParentId->folderId)。
开发者: licx 2026-12 全新重构
"""
import json
import os
import glob
import sys
import urllib.request
import urllib.error
from datetime import datetime

BASE = "http://127.0.0.1:8080/api/v1"
HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, "output")
os.makedirs(OUT_DIR, exist_ok=True)

# 绕过本机代理
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def http(method, path, token=None, body=None):
    url = BASE + path
    data = None
    headers = {"Content-Type": "application/json;charset=utf-8"}
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with OPENER.open(req, timeout=120) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "ignore")
        raise RuntimeError(f"HTTP {e.code} {path}: {raw}")


def login():
    r = http("POST", "/auth/login", body={
        "username": "admin", "password": "Admin@123", "captchaCode": "0000"
    })
    return r["data"]["tokenValue"]


def latest_export():
    files = sorted(glob.glob(os.path.join(OUT_DIR, "legacy_resource_export_*.json")))
    if not files:
        raise SystemExit("未找到导出文件, 请先运行 export_legacy_resource.py")
    return files[-1]


def to_int(v):
    try:
        return int(round(float(v))) if v is not None else None
    except (TypeError, ValueError):
        return None


def main():
    export_path = sys.argv[1] if len(sys.argv) > 1 else latest_export()
    with open(export_path, "r", encoding="utf-8") as f:
        raw = json.load(f)

    token = login()
    print("[1/4] 登录成功")

    # 旧 nodeid -> 新 sys_node.id (9b-1 已迁移, SysNode.oldId 保存旧 nodeid)
    nodes = http("GET", "/system/nodes/list", token=token)["data"] or []
    node_map = {}
    for n in nodes:
        if n.get("oldId") is not None:
            node_map[str(n["oldId"])] = n["id"]
    print(f"[2/4] 节点映射 {len(node_map)} 条: {node_map}")

    # 转换文件夹
    folders = []
    for r in raw.get("folders", []):
        old_node = r.get("nodeID")
        folders.append({
            "oldId": r.get("folderID"),
            "folderName": r.get("folderName"),
            "folderPath": r.get("folderPath"),
            "oldParentId": to_int(r.get("parentID")),
            "distributionEnabled": bool(r.get("distributionEnabled", 1)),
            "distributionPath": r.get("distributionPath"),
            "author": r.get("author"),
            "oldNodeId": to_int(old_node),
            "nodeId": node_map.get(str(old_node)) if old_node is not None else None,
            "createTime": r.get("creationTime"),
        })

    # 转换文件
    files = []
    for r in raw.get("files", []):
        old_node = r.get("nodeID")
        files.append({
            "oldId": r.get("fileID"),
            "fileName": r.get("fileName"),
            "originalName": r.get("fileName"),  # 旧系统 fileName 即存储名, 无独立原始名
            "fileDesc": r.get("fileDesc"),
            "fileSize": to_int(r.get("fileSize")),
            "fileType": r.get("fileType"),
            "oldParentId": to_int(r.get("parentID")),
            "distributionAddress": r.get("distributionAddress"),
            "author": r.get("author"),
            "oldNodeId": to_int(old_node),
            "nodeId": node_map.get(str(old_node)) if old_node is not None else None,
            "legacyEnabled": to_int(r.get("enabled")),
            "lastModify": r.get("lastModify"),
            "createTime": r.get("creationTime"),
            "storageType": "legacy",
        })

    print(f"[3/4] 转换完成: folders={len(folders)} files={len(files)}, 提交导入...")
    result = http("POST", "/resources/import", token=token, body={"folders": folders, "files": files})
    data = result.get("data", {})
    print("[4/4] 导入结果:")
    print(json.dumps(data, ensure_ascii=False, indent=2))

    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    out = os.path.join(OUT_DIR, f"import_resource_result_{ts}.json")
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"exportFile": os.path.basename(export_path), "result": data}, f,
                  ensure_ascii=False, indent=2)
    print("结果已保存:", out)


if __name__ == "__main__":
    main()
