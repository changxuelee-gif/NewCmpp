#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-6b 旧 CMPP 用户组/用户组关系/权限 只读导出
开发者: licx 2026-12 全新重构

红线: 旧生产库 rm-...rds.aliyuncs.com/fmdb 仅允许 SELECT/SHOW/information_schema,
      本脚本不执行任何写/DDL 操作。

导出内容:
  cmpp_group        -> 新 sys_user_group(组织分组, 按 old_id 幂等)
  cmpp_user_group   -> 新 sys_user_group_member(成员; 旧 userId 为自增主键, 导入时按 username 匹配新 sys_user)
  cmpp_authority    -> 仅导出参考(旧 powerpath 正则 + 位掩码绑定 groupid; 新系统权限由 sys_role/sys_menu RBAC 承接)

用法: python3 export_legacy_user_groups.py
"""
import json
import os
import datetime
import pymysql

# 旧生产库只读连接(口令曾明文, 建议轮换; 仅 SELECT)
DB = dict(
    host="rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com",
    port=3306, user="<LEGACY_DB_USER>", password="CHANGE_ME_LEGACY_DB_PASSWORD",
    database="fmdb", charset="utf8mb4", connect_timeout=12, read_timeout=30,
)
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)

        # 1) 探测 cmpp_user 用户名列(不同历史版本列名可能不同)
        cur.execute("SHOW COLUMNS FROM cmpp_user")
        user_cols = [r["Field"] for r in cur.fetchall()]
        user_col = next((c for c in ["username", "userName", "loginName", "loginname", "name", "cnName"] if c in user_cols), None)
        print("[INFO] cmpp_user 列:", user_cols)
        print("[INFO] 选用用户名列:", user_col)

        # 2) 用户组(主键别名 oldId, 与新系统导入契约一致)
        cur.execute("SELECT id AS oldId, groupName, remark FROM cmpp_group ORDER BY id")
        groups = cur.fetchall()

        # 3) 用户-用户组关系(JOIN 取用户名, 供导入时匹配新 sys_user)
        if user_col:
            sql = (f"SELECT ug.userId AS oldUserId, ug.groupId AS oldGroupId, "
                   f"u.`{user_col}` AS username "
                   f"FROM cmpp_user_group ug LEFT JOIN cmpp_user u ON u.id = ug.userId "
                   f"ORDER BY ug.groupId, ug.userId")
        else:
            sql = "SELECT userId AS oldUserId, groupId AS oldGroupId, NULL AS username FROM cmpp_user_group ORDER BY groupId, userId"
        cur.execute(sql)
        members = cur.fetchall()

        # 4) 旧权限(参考, 不自动写入 RBAC)
        cur.execute("SELECT id, type, permission, powerpath, groupid, permissionString "
                    "FROM cmpp_authority ORDER BY id")
        authorities = cur.fetchall()

        payload = {
            "exportTime": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            "source": f"{DB['host']}/{DB['database']}",
            "note": "cmpp_group/cmpp_user_group 可幂等导入新 sys_user_group/sys_user_group_member; "
                    "cmpp_authority 为旧路径正则权限, 新系统由 sys_role/sys_menu RBAC 承接, 仅作迁移参考。",
            "groups": groups,
            "members": members,
            "authorities": authorities,
        }
        ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
        out_path = os.path.join(OUT_DIR, f"legacy_user_groups_{ts}.json")
        with open(out_path, "w", encoding="utf-8") as f:
            json.dump(payload, f, ensure_ascii=False, indent=2, default=str)

        print(f"[OK] 导出用户组 {len(groups)} 条, 成员关系 {len(members)} 条, 旧权限 {len(authorities)} 条")
        print("[OK] 输出:", out_path)
        print("[INFO] 用户组:", [(g["id"], g["groupName"]) for g in groups])
    finally:
        conn.close()


if __name__ == "__main__":
    main()
