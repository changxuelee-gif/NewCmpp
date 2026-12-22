#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段9b-6b-2c 旧 CMPP 用户主数据(cmpp_user) 只读导出
开发者: licx 2026-12 全新重构

红线: 旧生产库 rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com/fmdb 仅允许 SELECT/SHOW/information_schema,
      本脚本不执行任何写/DDL 操作。

导出内容:
  cmpp_user -> 新 sys_user(按 oldId 幂等, 兼容 username 兜底)
  - password 为旧系统 32 位大写 MD5 截取前 16 位(AuthorityAction 第 442 行), 原样导出;
    导入后写入 sys_user.password, 首次登录成功由 AuthServiceImpl 升级为 BCrypt。
  - 旧 cmpp_user 无 node_id(用户与节点解耦), 节点访问授权走 sys_user_node(9b-6b);
    功能角色不自动绑定, 旧 cmpp_user_group 成员关系由 migration/usergroup/import_user_groups.py 按 username 补绑。

用法: python3 export_legacy_users.py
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

# 旧库列名 -> 导出 JSON 字段名(缺失列以 NULL 占位, 兼容不同历史版本)
WANTED_COLUMNS = [
    ("id", "oldId"),
    ("username", "username"),
    ("cnname", "cnName"),
    ("password", "password"),
    ("email", "email"),
    ("dept", "dept"),
    ("telphone", "phone"),
    ("sAMAccountName", "sAMAccountName"),
    ("state", "state"),
    ("banTime", "banTime"),
]


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**DB)
    try:
        cur = conn.cursor(pymysql.cursors.DictCursor)

        # 1) 探测实际列, 缺失列用 NULL 占位
        cur.execute("SHOW COLUMNS FROM cmpp_user")
        actual_cols = {r["Field"] for r in cur.fetchall()}
        select_parts = []
        for src, alias in WANTED_COLUMNS:
            if src in actual_cols:
                select_parts.append(f"`{src}` AS `{alias}`")
            else:
                select_parts.append(f"NULL AS `{alias}`")
        sql = "SELECT " + ", ".join(select_parts) + " FROM cmpp_user ORDER BY id"
        cur.execute(sql)
        users = cur.fetchall()

        # 2) 密码形态统计(不打印明文哈希, 仅统计长度分布, 便于核对迁移口径)
        len16 = sum(1 for u in users if u.get("password") and len(str(u["password"])) == 16)
        len32 = sum(1 for u in users if u.get("password") and len(str(u["password"])) == 32)
        empty_pwd = sum(1 for u in users if not u.get("password"))
        print(f"[INFO] cmpp_user 共 {len(users)} 行; 16位哈希={len16}, 32位哈希={len32}, 空密码={empty_pwd}")

        payload = {
            "exportTime": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            "source": f"{DB['host']}/{DB['database']}",
            "note": (
                "cmpp_user 可幂等导入新 sys_user; password 为旧16位大写MD5前16位, 原样保留, "
                "首次登录成功后升级 BCrypt; 旧用户无 node_id, 节点授权走 sys_user_node, "
                "功能角色由用户组导入(import_user_groups.py)按 username 补绑。"
            ),
            "users": users,
        }
        ts = datetime.datetime.now().strftime("%Y%m%d%H%M%S")
        out_path = os.path.join(OUT_DIR, f"legacy_users_{ts}.json")
        with open(out_path, "w", encoding="utf-8") as f:
            json.dump(payload, f, ensure_ascii=False, indent=2, default=str)

        print(f"[OK] 导出用户 {len(users)} 条")
        print("[OK] 输出:", out_path)
        print("[INFO] 账号清单:", [(u.get("oldId"), u.get("username"), u.get("cnName"), u.get("state")) for u in users])
    finally:
        conn.close()


if __name__ == "__main__":
    main()
