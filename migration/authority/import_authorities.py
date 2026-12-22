#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段13a 旧 cmpp_authority 幂等导入到新系统 sys_group_authority
开发者: licx 2026-12 全新重构

前置: 后端已启动(默认 http://127.0.0.1:8080), admin/Admin@123 可登录;
      建议先跑 migration/usergroup 把 cmpp_group 迁入 sys_user_group(按 old_id 映射)。

用法:
  python3 import_authorities.py [export_json_path] [--verify]
  不传路径时自动取 output/ 下最新 legacy_authorities_*.json
  --verify 导入后按 legacyId 集合抽样核对新库规则是否齐全(只读)。

导入语义(后端 SysGroupAuthorityService.importLegacyAuthorities):
  - 按 legacy_id(旧 cmpp_authority.id) 幂等 upsert, 重跑不产生重复;
  - 组映射: 优先 authorities[].groupId(新雪花), 否则 legacyGroupId -> sys_user_group.old_id;
    映射不上计入 groupMissing 并跳过(请先迁移用户组, 不自动建组以免脏数据);
  - authType 兼容旧字段 type; permission 位掩码规范化并由后端重算 permissionString;
  - source=legacy, batchId 记录本次迁移批次。
"""
import json
import os
import sys
import glob
import datetime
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
    files = sorted(glob.glob(os.path.join(here, "output", "legacy_authorities_*.json")))
    if not files:
        raise FileNotFoundError("output/ 下未找到 legacy_authorities_*.json, 请先运行 export_legacy_authorities.py")
    return files[-1]


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    do_verify = "--verify" in sys.argv
    path = args[0] if args else latest_export()
    with open(path, "r", encoding="utf-8") as f:
        payload = json.load(f)
    authorities = payload.get("authorities", [])
    print("[INFO] 导入文件:", path)
    print(f"[INFO] 权限规则 {len(authorities)} 条")

    token = login()
    batch_id = "auth-" + datetime.datetime.now().strftime("%Y%m%d%H%M%S")
    st, j = req("POST", "/system/group-authorities/import", token,
                {"batchId": batch_id, "authorities": authorities})
    print("[HTTP]", st)
    print(json.dumps(j, ensure_ascii=False, indent=2))
    if j.get("code") != 0:
        sys.exit(1)
    data = j.get("data") or {}
    print(f"[DONE] 新建 {data.get('authorityCreated')}, 更新 {data.get('authorityUpdated')}, "
          f"跳过 {data.get('authoritySkipped')}, 组缺失 {data.get('groupMissing')}")
    if data.get("errors"):
        print("[WARN] 错误:", data["errors"])

    report = {
        "importTime": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "sourceFile": os.path.basename(path),
        "batchId": batch_id,
        "response": data,
    }

    if do_verify:
        print("\n[VERIFY] 按 legacyId 集合核对新库规则...")
        # 旧组 old_id -> 新组 id
        _, gj = req("GET", "/system/user-groups/list", token)
        old_to_new = {}
        for g in (gj.get("data") or []):
            if g.get("oldId") is not None:
                old_to_new[int(g["oldId"])] = g["id"]
        missing = []
        checked_groups = 0
        for a in authorities:
            lgid = a.get("legacyGroupId")
            ngid = old_to_new.get(int(lgid)) if lgid is not None else None
            if ngid is None:
                continue
            checked_groups += 1
            _, rj = req("GET", f"/system/group-authorities/group/{ngid}", token)
            have = {str(x.get("legacyId")) for x in (rj.get("data") or []) if x.get("legacyId") is not None}
            if str(a.get("legacyId")) not in have:
                missing.append({"legacyId": a.get("legacyId"), "legacyGroupId": lgid})
        report["verify"] = {"checkedAuthorities": checked_groups, "missing": missing}
        print(f"[VERIFY] 可映射组规则 {checked_groups} 条, 缺失 {len(missing)} 条")
        if missing:
            print("[WARN] 缺失样例:", missing[:10])

    out_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")
    os.makedirs(out_dir, exist_ok=True)
    rp = os.path.join(out_dir, f"import_report_{datetime.datetime.now().strftime('%Y%m%d%H%M%S')}.json")
    with open(rp, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    print("[OK] 导入报告:", rp)
    if data.get("groupMissing"):
        print("[NEXT] 存在组缺失: 请先重跑 migration/usergroup/import_user_groups.py 迁移 cmpp_group, 再重跑本脚本(幂等)。")


if __name__ == "__main__":
    main()
