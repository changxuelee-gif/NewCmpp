#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段13a 旧 CMPP 权限路径规则(cmpp_authority) 只读导出
开发者: licx 2026-12 全新重构

红线: 旧生产库 rm-...rds.aliyuncs.com/fmdb 仅允许 SELECT/SHOW/information_schema,
      本脚本不执行任何写/DDL 操作。

旧系统权限模型(方法级核对自 cmpp_web):
  cmpp_group         用户组(组管理)
  cmpp_user_group    用户-组多对多
  cmpp_authority     组级权限路径规则:
                       type=0 排除(拒绝优先) / type=1 授权(允许)
                       permission 位掩码: 1查看 2添加 4修改 8删除 16发布
                       powerpath 正则(Java Pattern.matches 全匹配)
                       groupid 关联 cmpp_group.id
                       permissionString 中文描述(查看,添加,...)
  判定顺序(SecurityManager): 空路径放行 -> type=0 命中即拒 -> type=1 命中即放 -> 默认拒绝。

导出内容:
  authorities   旧 cmpp_authority 全量(字段规范为 legacyId/authType/legacyGroupId)
  groups        cmpp_group 快照(供导入时 old_id -> 新 sys_user_group 映射核对)
  userGroups    cmpp_user_group 快照(供用户-组聚合核对)

用法:
  python3 export_legacy_authorities.py
  # 可选环境变量覆盖连接:
  CMPP_LEGACY_DB_HOST=... CMPP_LEGACY_DB_USER=... CMPP_LEGACY_DB_PWD=... python3 export_legacy_authorities.py
"""
import json
import os
import datetime
import pymysql

# 旧生产库只读连接(口令曾明文出现, 上线前必须轮换; 仅 SELECT)
DB = dict(
    host=os.environ.get("CMPP_LEGACY_DB_HOST", "rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com"),
    port=int(os.environ.get("CMPP_LEGACY_DB_PORT", "3306")),
    user=os.environ.get("CMPP_LEGACY_DB_USER", "<LEGACY_DB_USER>"),
    password=os.environ.get("CMPP_LEGACY_DB_PWD", "CHANGE_ME_LEGACY_DB_PASSWORD"),
    database=os.environ.get("CMPP_LEGACY_DB_NAME", "fmdb"),
    charset="utf8mb4", connect_timeout=12, read_timeout=30,
)
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "output")


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)

        # 1) 权限路径规则(核心)
        cur.execute(
            "SELECT id AS legacyId, type AS authType, permission, powerpath, "
            "groupid AS legacyGroupId, permissionString "
            "FROM cmpp_authority ORDER BY id"
        )
        authorities = cur.fetchall()

        # 2) 用户组快照(映射核对)
        try:
            cur.execute("SELECT id AS legacyGroupId, groupName FROM cmpp_group ORDER BY id")
            groups = cur.fetchall()
        except Exception as e:
            print("[WARN] 读取 cmpp_group 失败(可能列名差异):", e)
            groups = []

        # 3) 用户-组关系快照(聚合核对)
        try:
            cur.execute("SELECT userId, groupId AS legacyGroupId FROM cmpp_user_group ORDER BY groupId, userId")
            user_groups = cur.fetchall()
        except Exception as e:
            print("[WARN] 读取 cmpp_user_group 失败:", e)
            user_groups = []

        payload = {
            "exportTime": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            "source": f"{DB['host']}/{DB['database']}",
            "model": "cmpp_authority: type(0排除/1授权) + permission位掩码(1查2增4改8删16发布) + powerpath正则(matches全匹配)",
            "note": "导入目标 sys_group_authority(保真), 组按 legacyGroupId -> sys_user_group.old_id 映射; "
                    "功能级菜单/接口权限仍由 sys_role/sys_menu RBAC 承接, 本表用于数据级路径规则迁移与双跑校验。",
            "authorities": authorities,
            "groups": groups,
            "userGroups": user_groups,
        }
        ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
        out_path = os.path.join(OUT_DIR, f"legacy_authorities_{ts}.json")
        with open(out_path, "w", encoding="utf-8") as f:
            json.dump(payload, f, ensure_ascii=False, indent=2, default=str)

        print(f"[OK] 导出权限规则 {len(authorities)} 条, 用户组 {len(groups)} 个, 用户-组关系 {len(user_groups)} 条")
        print("[OK] 输出:", out_path)
        # 按组汇总, 便于迁移前核对
        by_group = {}
        for a in authorities:
            by_group[a.get("legacyGroupId")] = by_group.get(a.get("legacyGroupId"), 0) + 1
        print("[INFO] 各旧组规则数:", by_group)
    finally:
        conn.close()


if __name__ == "__main__":
    main()
