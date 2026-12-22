#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-6b-2c 旧用户(cmpp_user) 幂等导入到新系统 sys_user
开发者: licx 2026-12 全新重构

前置: 后端已启动(默认 http://127.0.0.1:8080), admin/Admin@123 可登录。
用法:
  python3 import_users.py [export_json_path]
  不传路径时自动取 output/ 下最新的 legacy_users_*.json

导入语义(后端 SysUserService.importLegacyUsers):
  - 按 oldId(旧 cmpp_user.id) 幂等; 未命中再按 username 兜底(兼容种子/手工同名账号);
  - 旧 16 位 MD5 哈希原样写入 sys_user.password, 登录时兼容校验并在成功后升级 BCrypt;
    重跑时若库中密码已升级为 BCrypt($2 开头)则保留, 不会被旧哈希回退;
  - 旧库 NULL/空密码 -> 随机 BCrypt 占位(不可登录, 需管理员重置);
  - state -> status(0 正常 / 1 停用, 语义一致); telphone -> phone;
    dept/sAMAccountName/banTime 汇入 remark 留档;
  - 不自动绑定功能角色(最小权限); 成员关系请随后重跑 migration/usergroup/import_user_groups.py 按 username 补绑;
  - 旧用户无 node_id, nodeId 留空, 节点访问授权走 sys_user_node(9b-6b)。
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
        with urllib.request.urlopen(r, timeout=60) as resp:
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
    files = sorted(glob.glob(os.path.join(here, "output", "legacy_users_*.json")))
    if not files:
        raise FileNotFoundError("output/ 下未找到 legacy_users_*.json, 请先运行 export_legacy_users.py")
    return files[-1]


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else latest_export()
    with open(path, "r", encoding="utf-8") as f:
        payload = json.load(f)
    users = payload.get("users", [])
    print("[INFO] 导入文件:", path)
    print(f"[INFO] 用户 {len(users)} 条")

    token = login()
    st, j = req("POST", "/system/users/import-legacy", token, {"users": users})
    print("[HTTP]", st)
    print(json.dumps(j, ensure_ascii=False, indent=2))
    if j.get("code") != 0:
        sys.exit(1)
    data = j.get("data") or {}
    print(f"[DONE] 新建用户 {data.get('userCreated')}, 更新用户 {data.get('userUpdated')}, "
          f"跳过 {data.get('userSkipped')}")
    if data.get("errors"):
        print("[WARN] 错误:", data["errors"])
    print("[NEXT] 请重跑 migration/usergroup/import_user_groups.py 按 username 补绑用户组成员。")


if __name__ == "__main__":
    main()
