#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 旧库 frm_* 表全量盘点器（阶段5 配套 / 迁移范围圈定）
================================================================
开发者: licx 2026-12 全新重构

职责:
  只读连接旧生产库 fmdb, 盘点全部 frm_* 可视化业务表:
    1) information_schema 取估算行数 / 数据大小 / 索引大小 / 引擎 / 注释 / 时间;
    2) 关联系统表 cmpp_formconfig(formId,name,tableName,folder) 补表单中文名;
    3) 按表名后缀与是否有表单定义, 自动分类:
         active_form   正式表 frm_<id> 且有表单定义  -> 候选迁移(预填 Y)
         orphan_main   正式表 frm_<id> 但无表单定义  -> 待确认(可能已删表单残留)
         backup        _bak/_backup/_copy/_tmp/_old/_test 等备份副本临时表 -> 默认 N
         suffix_other  其他非标准后缀(日期/未知)      -> 待确认
    4) 产出:
         - frm_tables_inventory_<ts>.csv  全量 503 行, 带「是否迁移(Y/N)」勾选列(UTF-8 BOM, Excel 直开)
         - frm_tables_inventory_<ts>.md   分类汇总 + Top 大表 + 各分类明细, 便于语雀/文档留档

安全红线:
  仅查询 information_schema 与 cmpp_formconfig(SELECT), 绝不写旧库、绝不 DDL。
  TABLE_ROWS 为 InnoDB 估算值(可能偏差), 不默认对大表 COUNT(*);
  如需精确行数可加 --exact-rows(会逐表 COUNT, 大表较慢, 请低峰使用)。

用法:
  python3 inventory_frm_tables.py \
    --host rm-xxx.mysql.rds.aliyuncs.com --port 3306 \
    --user <LEGACY_DB_USER> --password 'CHANGE_ME_LEGACY_DB_PASSWORD' --db fmdb \
    --out-dir output
"""
import argparse
import csv
import re
import sys
from datetime import datetime

import pymysql

# frm_<数字id> 或 frm_<数字id>_<后缀>
NAME_RE = re.compile(r"^frm_(\d+)(?:_(.+))?$", re.IGNORECASE)
# 备份/副本/临时/旧版/测试 后缀特征
BACKUP_RE = re.compile(
    r"(bak|backup|copy|tmp|temp|old|test|demo|_2$|_3$|_4$|_copy\d*|_bak\d*|_20\d{6})",
    re.IGNORECASE,
)

CSV_HEADERS = [
    "表名", "表单ID", "表单名称", "所属目录", "表分类", "估算行数",
    "数据MB", "索引MB", "总MB", "引擎", "表注释", "创建时间", "更新时间",
    "迁移建议", "是否迁移(Y/N)", "迁移批次/备注",
]


def classify(table_name: str, form_id: str, has_def: bool):
    """返回 (分类码, 中文分类, 建议, 预填勾选)。"""
    m = NAME_RE.match(table_name)
    suffix = m.group(2) if m else None
    if suffix:
        if BACKUP_RE.search(suffix):
            return "backup", "备份/副本/临时表", "默认不迁移（备份/副本/临时，建议 N）", "N"
        return "suffix_other", "其他后缀表(待确认)", "非标准后缀，请人工确认是否业务表", ""
    # 无后缀 = 正式命名
    if has_def:
        return "active_form", "正式业务表(有表单定义)", "候选迁移（正式业务表，建议 Y）", "Y"
    return "orphan_main", "孤儿正式表(无表单定义)", "无 cmpp_formconfig 定义，可能为废弃/残留，请确认", ""


def fmt_dt(v):
    if v is None:
        return ""
    try:
        return v.strftime("%Y-%m-%d %H:%M:%S")
    except Exception:
        return str(v)


def main():
    ap = argparse.ArgumentParser(description="盘点旧库全部 frm_* 表并生成可勾选清单")
    ap.add_argument("--host", required=True)
    ap.add_argument("--port", type=int, default=3306)
    ap.add_argument("--user", required=True)
    ap.add_argument("--password", required=True)
    ap.add_argument("--db", default="fmdb")
    ap.add_argument("--out-dir", default="output")
    ap.add_argument("--exact-rows", action="store_true",
                    help="逐表 COUNT(*) 取精确行数(大表慢, 默认关, 仅估算)")
    args = ap.parse_args()

    conn = pymysql.connect(
        host=args.host, port=args.port, user=args.user, password=args.password,
        database=args.db, charset="utf8mb4", connect_timeout=15, read_timeout=120,
    )
    cur = conn.cursor(pymysql.cursors.DictCursor)

    # 1) 表单定义映射(formId / tableName 双索引)
    cur.execute(
        "SELECT formId, name, tableName, nodeid, isSysForm, folder "
        "FROM cmpp_formconfig"
    )
    form_by_id = {}
    form_by_table = {}
    for r in cur.fetchall():
        fid = str(r.get("formId") or "").strip()
        if fid:
            form_by_id[fid] = r
        tn = (r.get("tableName") or "").strip().lower()
        if tn:
            form_by_table[tn] = r

    # 2) 全部 frm_* 表
    cur.execute(
        """
        SELECT table_name AS tname, table_rows AS est_rows,
               data_length AS data_bytes, index_length AS index_bytes,
               engine, table_comment AS comment, create_time, update_time
        FROM information_schema.tables
        WHERE table_schema=%s AND LEFT(table_name, 4) = 'frm_'
        ORDER BY data_length + index_length DESC
        """,
        (args.db,),
    )
    tables = cur.fetchall()

    # 3) 可选精确行数(默认不做, 避免大表 COUNT 压力)
    exact = {}
    if args.exact_rows:
        print("[warn] --exact-rows 已开启, 逐表 COUNT(*), 大表可能耗时较长 ...", file=sys.stderr)
        for i, t in enumerate(tables, 1):
            tn = t["tname"]
            try:
                cur.execute(f"SELECT COUNT(*) AS c FROM `{tn}`")
                exact[tn] = cur.fetchone()["c"]
            except Exception as e:  # 视图/权限/损坏等
                exact[tn] = None
            if i % 25 == 0:
                print(f"  exact rows {i}/{len(tables)}", file=sys.stderr)

    rows = []
    for t in tables:
        tn = t["tname"]
        m = NAME_RE.match(tn)
        fid = m.group(1) if m else ""
        form = form_by_id.get(fid) or form_by_table.get(tn.lower())
        has_def = form is not None
        cat, cat_cn, suggest, prefill = classify(tn, fid, has_def)
        data_mb = (t["data_bytes"] or 0) / 1024 / 1024
        idx_mb = (t["index_bytes"] or 0) / 1024 / 1024
        total_mb = data_mb + idx_mb
        est = exact.get(tn, t["est_rows"])
        rows.append({
            "表名": tn,
            "表单ID": fid,
            "表单名称": (form or {}).get("name", "") if form else "",
            "所属目录": (form or {}).get("folder", "") if form else "",
            "表分类": cat_cn,
            "估算行数": est if est is not None else "",
            "数据MB": round(data_mb, 1),
            "索引MB": round(idx_mb, 1),
            "总MB": round(total_mb, 1),
            "引擎": t["engine"] or "",
            "表注释": (t["comment"] or "").strip(),
            "创建时间": fmt_dt(t["create_time"]),
            "更新时间": fmt_dt(t["update_time"]),
            "迁移建议": suggest,
            "是否迁移(Y/N)": prefill,
            "迁移批次/备注": "",
            "_cat": cat,
            "_total_bytes": (t["data_bytes"] or 0) + (t["index_bytes"] or 0),
        })

    conn.close()

    # 4) 写 CSV(UTF-8 BOM, Excel 直开)
    import os
    os.makedirs(args.out_dir, exist_ok=True)
    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    csv_path = os.path.join(args.out_dir, f"frm_tables_inventory_{ts}.csv")
    with open(csv_path, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=CSV_HEADERS)
        w.writeheader()
        for r in rows:
            w.writerow({k: r[k] for k in CSV_HEADERS})

    # 5) 汇总 + Markdown
    cats = {}
    for r in rows:
        c = cats.setdefault(r["_cat"], {"n": 0, "rows": 0, "bytes": 0})
        c["n"] += 1
        c["bytes"] += r["_total_bytes"]
        try:
            c["rows"] += int(r["估算行数"] or 0)
        except (TypeError, ValueError):
            pass

    cat_order = [
        ("active_form", "正式业务表(有表单定义)"),
        ("orphan_main", "孤儿正式表(无表单定义)"),
        ("backup", "备份/副本/临时表"),
        ("suffix_other", "其他后缀表(待确认)"),
    ]
    total_gb = sum(r["_total_bytes"] for r in rows) / 1024 ** 3

    def md_table(subset, limit=None):
        lines = ["| 表名 | 表单ID | 表单名称 | 分类 | 估算行数 | 总MB | 建议 |",
                 "|---|---:|---|---|---:|---:|---|"]
        data = subset if limit is None else subset[:limit]
        for r in data:
            lines.append(
                f"| `{r['表名']}` | {r['表单ID']} | {r['表单名称'] or '—'} | "
                f"{r['表分类']} | {r['估算行数']} | {r['总MB']} | {r['迁移建议']} |"
            )
        return "\n".join(lines)

    md = []
    md.append(f"# CMPP 旧库 frm_* 表迁移范围盘点（{datetime.now():%Y-%m-%d %H:%M}）\n")
    md.append("> 只读盘点（information_schema + cmpp_formconfig），未对旧库做任何写/DDL。")
    md.append("> 行数为 InnoDB 估算值（`TABLE_ROWS`，可能偏差）；精确行数可加 `--exact-rows`。\n")
    md.append(f"## 一、总览：共 **{len(rows)}** 张 frm_* 表，合计约 **{total_gb:.2f} GB**\n")
    md.append("| 分类 | 表数量 | 估算行数合计 | 体积合计(GB) | 默认勾选 |")
    md.append("|---|---:|---:|---:|---|")
    default_map = {"active_form": "Y（候选）", "orphan_main": "留空待确认",
                   "backup": "N（默认不迁）", "suffix_other": "留空待确认"}
    for code, label in cat_order:
        c = cats.get(code, {"n": 0, "rows": 0, "bytes": 0})
        md.append(f"| {label} | {c['n']} | {c['rows']:,} | {c['bytes']/1024**3:.2f} | {default_map[code]} |")
    md.append("")

    md.append("## 二、Top 30 大表（按体积降序）\n")
    md.append(md_table(rows, 30))
    md.append("")

    active = [r for r in rows if r["_cat"] == "active_form"]
    orphan = [r for r in rows if r["_cat"] == "orphan_main"]
    backup = [r for r in rows if r["_cat"] == "backup"]
    other = [r for r in rows if r["_cat"] == "suffix_other"]

    md.append(f"## 三、正式业务表（有表单定义，{len(active)} 张，候选迁移）\n")
    md.append(md_table(active))
    md.append("")
    md.append(f"## 四、孤儿正式表（无 cmpp_formconfig 定义，{len(orphan)} 张，需人工确认）\n")
    md.append(md_table(orphan))
    md.append("")
    md.append(f"## 五、备份/副本/临时表（{len(backup)} 张，默认不迁移）\n")
    md.append(md_table(backup))
    md.append("")
    md.append(f"## 六、其他后缀表（{len(other)} 张，待确认）\n")
    md.append(md_table(other))
    md.append("")

    md.append("## 七、勾选与回传方式\n")
    md.append("1. 打开同目录 CSV（UTF-8 BOM，Excel 直接打开不乱码）；")
    md.append("2. 在「是否迁移(Y/N)」列复核/修改：`Y`=迁移、`N`=不迁移，留空=待确认；")
    md.append("3. 可在「迁移批次/备注」填写批次号或说明（如 `BSTAGE6`、`仅迁近一年`）；")
    md.append("4. 回传 CSV 后，按 `Y` 列表用 `migrate_frm_data.py --form-ids ...` 分批迁移，")
    md.append("   大表走 `--batch-size` 游标分批 + `--batch-id` 批次可回滚，`_bak/_copy` 默认跳过。\n")
    md.append("## 八、复现命令\n")
    md.append("```bash")
    md.append("python3 inventory_frm_tables.py --host <旧库> --user <u> --password <p> --db fmdb --out-dir output")
    md.append("# 可选精确行数(慢): 追加 --exact-rows")
    md.append("```")

    md_path = os.path.join(args.out_dir, f"frm_tables_inventory_{ts}.md")
    with open(md_path, "w", encoding="utf-8") as f:
        f.write("\n".join(md))

    # 控制台摘要
    print(f"CSV  -> {csv_path}")
    print(f"MD   -> {md_path}")
    print(f"total={len(rows)} tables, {total_gb:.2f} GB")
    for code, label in cat_order:
        c = cats.get(code, {"n": 0, "rows": 0, "bytes": 0})
        print(f"  {label:28s} n={c['n']:4d} rows~{c['rows']:>12,} GB={c['bytes']/1024**3:8.2f}")


if __name__ == "__main__":
    main()
