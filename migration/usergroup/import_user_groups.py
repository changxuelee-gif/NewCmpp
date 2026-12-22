#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-6b 旧用户组/成员 幂等导入到新系统
开发者: licx 2026-12 全新重构

前置: 后端已启动(默认 http://127.0.0.1:8080), admin/Admin@123 可登录。
用法:
  python3 import_user_groups.py [export_json_path]
  不传路径时自动取 output/ 下最新的 legacy_user_groups_*.json

导入语义(后端 SysUserGroupService.importLegacy):
  - 组按 old_id 幂等; old_id 未命中时按组名兜底合并种子组(开发人员/系统管理员/运营人员);
  - 成员旧 userId 为旧自增主键, 按导出的 username 匹配新 sys_user.username;
    匹配不上计入 memberSkipped(待用户主数据迁移后重跑本脚本即可补绑);
  - cmpp_authority 不自动写入(新系统权限走 RBAC), 仅随导出 JSON 留档参考。
"""
import json
import os
import sys
import glob
import urllib.request
import urllib.error

BASE = os.environ.get("CMPP_API_BASE", "http://127.0.0.1:8080/api/v1")
USERNAME = os.environ.get("CMPP_ADMIN_USER", "admin")
PASSWORD = os.environ.get("CMPP_ADMIN_PWD", "Admin@123")


def req(method, path, token=None, body=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    r = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(r, timeout=30) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read().decode("utf-8"))
        except Exception:
            return e.code, {"code": -1, "message": f"HTTP {e.code}"}


def login():
    _, j = req("POST", "/auth/login", body={"username": USERNAME, "password": PASSWORD, "captchaCode": "0000"})
    if j.get("code") != 0:
        raise RuntimeError(f"admin 登录失败: {j}")
    return j["data"]["tokenValue"]


def latest_export():
    here = os.path.dirname(os.path.abspath(__file__))
    files = sorted(glob.glob(os.path.join(here, "output", "legacy_user_groups_*.json")))
    if not files:
        raise FileNotFoundError("output/ 下未找到 legacy_user_groups_*.json, 请先运行 export_legacy_user_groups.py")
    return files[-1]


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else latest_export()
    with open(path, "r", encoding="utf-8") as f:
        payload = json.load(f)
    print("[INFO] 导入文件:", path)
    print(f"[INFO] 组 {len(payload.get('groups', []))} 条, 成员 {len(payload.get('members', []))} 条")

    token = login()
    body = {"groups": payload.get("groups", []), "members": payload.get("members", [])}
    st, j = req("POST", "/system/user-groups/import", token, body)
    print("[HTTP]", st)
    print(json.dumps(j, ensure_ascii=False, indent=2))
    if j.get("code") != 0:
        sys.exit(1)
    data = j.get("data") or {}
    print(f"[DONE] 新建组 {data.get('groupCreated')}, 更新组 {data.get('groupUpdated')}, "
          f"新建成员 {data.get('memberCreated')}, 跳过成员 {data.get('memberSkipped')}")
    if data.get("errors"):
        print("[WARN] 错误:", data["errors"])


if __name__ == "__main__":
    main()
