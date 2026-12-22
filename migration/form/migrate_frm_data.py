#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP frm_* 历史数据迁移器（阶段5）
================================================================
开发者: licx 2026-12 全新重构

职责:
  只读连接旧生产库 fmdb, 把 frm_<formId> 业务表数据分批读取,
  经新系统 POST /api/v1/forms/{newFormId}/data/import-batch 落入 form_data(data_json),
  每批带统一 batch_id, 支持按批次一键回滚(逻辑删除)。

前置:
  1) 已运行 export_legacy_forms.py 导出旧表单定义;
  2) 已通过 POST /api/v1/forms/import/legacy 导入定义(后端按 formCode=旧formId 幂等);
  3) 本脚本登录新系统后拉取表单列表, 建立 旧formId(formCode) -> 新form_def.id 映射。

安全:
  - 旧库仅 SELECT / SHOW, 绝不写;
  - 默认跳过 _bak / _copy / _tmp 等备份副本表(可用 --include-backup 显式包含);
  - 默认 --dry-run 只读取与统计, 不调用写入接口; 确认后去掉 --dry-run 真正迁移;
  - 迁移写入新库 form_data, 不触碰旧库; 回滚仅按 batch_id 逻辑删除新库数据。

用法(小表演练):
  python3 migrate_frm_data.py \
    --old-host rm-xxx.mysql.rds.aliyuncs.com --old-user <LEGACY_DB_USER> --old-password 'xxx' \
    --api-base http://127.0.0.1:8080 \
    --login admin --password 'Admin@123' \
    --form-ids 224,212 --limit 50 --batch-size 100 --dry-run

正式迁移:
  python3 migrate_frm_data.py ... --form-ids 224,212 --batch-size 1000 --batch-id B20261218

回滚某批次:
  python3 migrate_frm_data.py ... --rollback B20261218

输出:
  output/migration_report_<batchId>.json / .md
"""
import argparse
import json
import os
import sys
import time
import urllib.request
import urllib.error
from datetime import datetime, date

import pymysql

# 旧库备份/副本表后缀, 默认跳过(这些是历史备份, 不应作为正式业务数据迁移)
BACKUP_SUFFIXES = ("_bak", "_copy", "_tmp", "_backup", "_old")


# ---------------- 新系统 HTTP 客户端(零第三方依赖, 仅标准库) ----------------

class NewApiClient:
    def __init__(self, base, token=None, login=None, password=None):
        self.base = base.rstrip("/")
        self.token = token
        if not self.token and login and password:
            self.token = self._login(login, password)

    def _login(self, username, password):
        body = json.dumps({"username": username, "password": password,
                           "captchaCode": "0000"}).encode("utf-8")
        req = urllib.request.Request(
            self.base + "/api/v1/auth/login", data=body,
            headers={"Content-Type": "application/json"}, method="POST")
        # 绕开本机代理
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        with opener.open(req, timeout=30) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
        if payload.get("code") != 0:
            raise RuntimeError("登录失败: %s" % payload.get("message"))
        return payload["data"]["tokenValue"]

    def _request(self, method, path, body=None):
        url = self.base + path
        data = None
        headers = {"Authorization": "Bearer " + self.token}
        if body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        try:
            with opener.open(req, timeout=120) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "ignore")
            raise RuntimeError("HTTP %s %s -> %s" % (e.code, path, detail[:500]))

    def list_forms(self):
        """拉全部表单定义, 返回 formCode -> {id,formName} 映射。"""
        mapping = {}
        page_num, page_size = 1, 200
        while True:
            r = self._request("GET", "/api/v1/forms/page?pageNum=%d&pageSize=%d" % (page_num, page_size))
            data = r.get("data") or {}
            for f in data.get("records", []):
                code = f.get("formCode")
                if code is not None:
                    mapping[str(code)] = {"id": str(f.get("id")), "formName": f.get("formName")}
            total = int(data.get("total") or 0)
            if page_num * page_size >= total or not data.get("records"):
                break
            page_num += 1
        return mapping

    def import_batch(self, new_form_id, batch_id, rows, skip_validation=True):
        # skipValidation=True: 迁移保真模式, 旧库 null/越界值先全量入库; --strict 时关闭
        return self._request("POST", "/api/v1/forms/%s/data/import-batch" % new_form_id,
                             {"batchId": batch_id, "rows": rows, "skipValidation": skip_validation})

    def rollback_batch(self, batch_id):
        return self._request("DELETE", "/api/v1/forms/data/batch/%s" % batch_id)

    def data_total(self, new_form_id):
        r = self._request("GET", "/api/v1/forms/%s/data/page?pageNum=1&pageSize=1" % new_form_id)
        return int((r.get("data") or {}).get("total") or 0)


# ---------------- 旧库读取 ----------------

def connect_old(args):
    return pymysql.connect(
        host=args.old_host, port=args.old_port, user=args.old_user,
        password=args.old_password, database=args.old_db, charset="utf8mb4",
        cursorclass=pymysql.cursors.DictCursor, connect_timeout=15, read_timeout=300,
    )


def list_frm_tables(conn, only_ids=None, include_backup=False):
    """返回 [(formId, tableName, rowCount)]; 优先用 cmpp_formconfig.tableName, 兜底 frm_<id>。"""
    out = []
    with conn.cursor() as cur:
        cur.execute("SELECT formId, name, tableName FROM cmpp_formconfig")
        cfg = {str(r["formId"]): (r.get("name"), r.get("tableName")) for r in cur.fetchall()}

        cur.execute("SHOW TABLES")
        all_tables = [list(r.values())[0] for r in cur.fetchall()]
        for t in all_tables:
            if not t.lower().startswith("frm_"):
                continue
            suffix = t[4:]
            if not suffix.isdigit():
                continue
            fid = suffix
            if only_ids and fid not in only_ids:
                continue
            if not include_backup and t.lower().endswith(BACKUP_SUFFIXES):
                continue
            # 行数(information_schema 近似值, 仅用于报告; 精确值用 COUNT)
            try:
                cur.execute("SELECT COUNT(*) c FROM `%s`" % t)
                cnt = cur.fetchone()["c"]
            except Exception:
                cnt = -1
            name, cfg_table = cfg.get(fid, (None, None))
            out.append({"formId": fid, "table": t, "cfgName": name,
                        "cfgTable": cfg_table, "rowCount": cnt})
    return out


def serialize_value(v):
    if isinstance(v, (datetime, date)):
        return v.isoformat(sep=" ")
    if isinstance(v, bytes):
        try:
            return v.decode("utf-8")
        except UnicodeDecodeError:
            return v.hex()
    if isinstance(v, (int, float, str, bool)) or v is None:
        return v
    return str(v)


def fetch_batch(conn, table, last_id, batch_size, has_id_pk):
    """按主键 id 游标分批; 无 id 列时退化为 LIMIT/OFFSET(仅小表)。"""
    with conn.cursor() as cur:
        if has_id_pk:
            sql = "SELECT * FROM `%s` WHERE id > %%s ORDER BY id ASC LIMIT %%s" % table
            cur.execute(sql, (last_id, batch_size))
        else:
            sql = "SELECT * FROM `%s` ORDER BY 1 ASC LIMIT %%s OFFSET %%s" % table
            cur.execute(sql, (batch_size, last_id))  # last_id 复用为 offset
        return cur.fetchall()


def table_has_id_pk(conn, table):
    with conn.cursor() as cur:
        cur.execute("SHOW COLUMNS FROM `%s`" % table)
        cols = {r["Field"]: r for r in cur.fetchall()}
        return "id" in cols


# ---------------- 主流程 ----------------

def main():
    ap = argparse.ArgumentParser(description="frm_* 历史数据迁移器(经新系统批量导入接口)")
    ap.add_argument("--old-host", required=True)
    ap.add_argument("--old-port", type=int, default=3306)
    ap.add_argument("--old-user", required=True)
    ap.add_argument("--old-password", required=True)
    ap.add_argument("--old-db", default="fmdb")
    ap.add_argument("--api-base", default="http://127.0.0.1:8080")
    ap.add_argument("--token", default="", help="直接传 Bearer token(优先于登录)")
    ap.add_argument("--login", default="admin")
    ap.add_argument("--password", default="Admin@123")
    ap.add_argument("--form-ids", default="", help="逗号分隔旧 formId; 缺省扫描全部正式 frm_* 表")
    ap.add_argument("--limit", type=int, default=0, help="每表最多迁移行数(演练用, 0=不限)")
    ap.add_argument("--batch-size", type=int, default=1000)
    ap.add_argument("--batch-id", default="", help="统一批次号; 缺省 B<时间戳>")
    ap.add_argument("--dry-run", action="store_true", help="只读取统计, 不调用写入接口")
    ap.add_argument("--strict", action="store_true", help="严格 Schema 校验(默认迁移保真: 跳过必填/选项校验)")
    ap.add_argument("--include-backup", action="store_true", help="包含 _bak/_copy 等备份表")
    ap.add_argument("--rollback", default="", help="按批次号回滚(逻辑删除), 不迁移")
    ap.add_argument("--out-dir", default="output")
    args = ap.parse_args()

    os.makedirs(args.out_dir, exist_ok=True)
    client = NewApiClient(args.api_base, token=args.token or None,
                          login=args.login, password=args.password)

    # 回滚模式
    if args.rollback:
        print("[ROLLBACK] 批次 %s ..." % args.rollback)
        r = client.rollback_batch(args.rollback)
        print("[OK] 回滚结果: %s" % json.dumps(r, ensure_ascii=False))
        return

    only_ids = {x.strip() for x in args.form_ids.split(",") if x.strip()} or None
    conn = connect_old(args)
    batch_id = args.batch_id or ("B" + datetime.now().strftime("%Y%m%d%H%M%S"))
    report = {"batchId": batch_id, "dryRun": args.dry_run, "startedAt": datetime.now().isoformat(timespec="seconds"),
              "forms": []}
    try:
        tables = list_frm_tables(conn, only_ids, args.include_backup)
        print("[INFO] 命中 %d 张 frm_* 表(已%s备份表)" %
              (len(tables), "包含" if args.include_backup else "跳过"))

        # 新系统 formCode -> formId 映射
        form_map = {} if args.dry_run else client.list_forms()
        if not args.dry_run:
            print("[INFO] 新系统表单定义 %d 套" % len(form_map))

        for t in tables:
            fid, table = t["formId"], t["table"]
            item = {"formId": fid, "table": table, "cfgName": t["cfgName"],
                    "sourceRowCount": t["rowCount"], "newFormId": None,
                    "migrated": 0, "success": 0, "failed": 0, "batches": 0,
                    "errors": [], "samples": [], "status": "pending"}
            if not args.dry_run and fid not in form_map:
                item["status"] = "skipped_no_definition"
                item["error"] = "新系统无 formCode=%s 的表单定义, 请先导入旧配置" % fid
                print("[SKIP] frm_%s 新系统无对应定义" % fid)
                report["forms"].append(item)
                continue

            new_form_id = form_map.get(fid, {}).get("id") if not args.dry_run else None
            item["newFormId"] = new_form_id
            has_pk = table_has_id_pk(conn, table)
            last_id = 0 if has_pk else 0
            offset = 0
            total_read = 0
            t0 = time.time()
            try:
                while True:
                    if has_pk:
                        rows = fetch_batch(conn, table, last_id, args.batch_size, True)
                    else:
                        rows = fetch_batch(conn, table, offset, args.batch_size, False)
                    if not rows:
                        break
                    if args.limit and total_read + len(rows) > args.limit:
                        rows = rows[:max(0, args.limit - total_read)]
                        if not rows:
                            break

                    # 序列化 + 注入 __bizKey(旧主键 id)
                    payload = []
                    for r in rows:
                        clean = {k: serialize_value(v) for k, v in r.items()}
                        biz = clean.get("id")
                        clean["__bizKey"] = str(biz) if biz is not None else None
                        payload.append(clean)
                        if len(item["samples"]) < 3:
                            item["samples"].append({k: clean[k] for k in list(clean)[:8]})

                    if not args.dry_run:
                        resp = client.import_batch(new_form_id, batch_id, payload,
                                                   skip_validation=not args.strict)
                        d = resp.get("data") or {}
                        item["success"] += int(d.get("success") or 0)
                        item["failed"] += int(d.get("failed") or 0)
                        item["batches"] += 1
                        for e in (d.get("errors") or [])[:20]:
                            item["errors"].append(e)
                    else:
                        item["success"] += len(payload)

                    total_read += len(rows)
                    if has_pk:
                        last_id = rows[-1].get("id")
                    else:
                        offset += len(rows)
                    if args.limit and total_read >= args.limit:
                        break
                    if len(rows) < args.batch_size:
                        break

                item["migrated"] = total_read
                item["status"] = "ok" if item["failed"] == 0 else "partial"
                item["costSeconds"] = round(time.time() - t0, 2)
                print("[%s] frm_%s 读取 %d 行, 成功 %d, 失败 %d (%.1fs)" %
                      (item["status"], fid, total_read, item["success"], item["failed"], item["costSeconds"]))
            except Exception as e:
                item["status"] = "error"
                item["error"] = str(e)[:500]
                print("[ERROR] frm_%s: %s" % (fid, e))
            report["forms"].append(item)
    finally:
        conn.close()

    report["finishedAt"] = datetime.now().isoformat(timespec="seconds")
    report["totalMigrated"] = sum(f.get("success", 0) for f in report["forms"])
    report["totalFailed"] = sum(f.get("failed", 0) for f in report["forms"])

    json_path = os.path.join(args.out_dir, "migration_report_%s.json" % batch_id)
    with open(json_path, "w", encoding="utf-8") as fp:
        json.dump(report, fp, ensure_ascii=False, indent=2)

    md_path = os.path.join(args.out_dir, "migration_report_%s.md" % batch_id)
    with open(md_path, "w", encoding="utf-8") as fp:
        fp.write("# frm_* 数据迁移报告 %s\n\n" % batch_id)
        fp.write("- 模式: %s\n" % ("DRY-RUN 演练" if args.dry_run else "正式迁移"))
        fp.write("- 开始: %s / 结束: %s\n" % (report["startedAt"], report["finishedAt"]))
        fp.write("- 合计成功: **%d**, 失败: **%d**\n\n" % (report["totalMigrated"], report["totalFailed"]))
        fp.write("| 旧formId | 源表 | 源行数 | 新formId | 成功 | 失败 | 批次 | 状态 |\n")
        fp.write("|---|---|---:|---|---:|---:|---:|---|\n")
        for f in report["forms"]:
            fp.write("| %s | %s | %s | %s | %d | %d | %d | %s |\n" % (
                f["formId"], f["table"], f["sourceRowCount"], f.get("newFormId") or "-",
                f["success"], f["failed"], f["batches"], f["status"]))
        fp.write("\n## 错误明细(每表前 20 条)\n\n")
        for f in report["forms"]:
            if f.get("errors"):
                fp.write("### frm_%s\n" % f["formId"])
                for e in f["errors"]:
                    fp.write("- 行%s: %s\n" % (e.get("index"), e.get("message")))
    print("[OK] 报告: %s / %s" % (json_path, md_path))


if __name__ == "__main__":
    main()
