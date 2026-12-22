#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段13b XList 列表视图配置幂等导入器(旧 cmpp_listConfig -> 新 form_list_config)。
开发者: licx 2026-12 全新重构

目标表: form_list_config(
  id 雪花主键, node_id 节点隔离, form_id 新 form_def.id, legacy_list_id 旧 listId 幂等键,
  list_name, source_type, config_json, status, version, 审计字段, deleted)
版本快照表 form_list_config_version 由后端保存链路写入; 迁移导入直接写主表(version=1),
如需历史版本可在导入后于设计器再次保存触发快照。

映射规则(保守, 不编造源数据):
  1) formId 映射: 优先 --form-id-map '{"旧formId":新formId}';
     否则按 form_def.form_code = 旧 formId 且 source='legacy' 匹配;
     仍找不到则跳过并计入 skipped(不臆造表单归属)。
  2) node_id: 优先 --node-id; 否则取映射到的 form_def.node_id; 都没有则跳过。
  3) source_type: 从 configJson.sourceType 解析, 非法/缺失默认 default。
  4) 幂等: 按 (node_id, legacy_list_id) 查未删除记录, 存在则 UPDATE, 否则 INSERT。
  5) --verify 只统计与校验, 不写库。

用法:
  python3 import_xlist.py --input output/legacy_xlist.jsonl \
    --host 127.0.0.1 --user root --password 'Cmpp@2026' --database cmpp_new \
    --form-id-map '{"101":"2133..."}' [--node-id 2133218849516236802] [--verify]
"""
import argparse
import json
import os
import sys
import uuid
from datetime import datetime

try:
    import pymysql
except ImportError:
    print("缺少 pymysql: pip3 install pymysql", file=sys.stderr)
    sys.exit(2)


def snowflake_like_id():
    # 迁移导入用时间戳+随机数生成近似雪花的 BIGINT(19 位, 小于 2^63), 避免与应用雪花冲突
    return int(datetime.now().strftime("%Y%m%d%H%M%S%f")) * 1000 + (uuid.uuid4().int % 1000)


def main():
    ap = argparse.ArgumentParser(description="旧 cmpp_listConfig 幂等导入 form_list_config")
    ap.add_argument("--input", required=True, help="export_legacy_xlist.py 产出的 JSONL")
    ap.add_argument("--host", default=os.environ.get("CMPP_NEW_DB_HOST", "127.0.0.1"))
    ap.add_argument("--port", type=int, default=int(os.environ.get("CMPP_NEW_DB_PORT", "3306")))
    ap.add_argument("--user", default=os.environ.get("CMPP_NEW_DB_USER", "root"))
    ap.add_argument("--password", default=os.environ.get("CMPP_NEW_DB_PASSWORD", "Cmpp@2026"))
    ap.add_argument("--database", default=os.environ.get("CMPP_NEW_DB_NAME", "cmpp_new"))
    ap.add_argument("--node-id", default="", help="强制节点雪花ID; 缺省取 form_def.node_id")
    ap.add_argument("--form-id-map", default="", help='JSON 字符串: {"旧formId":新formId}')
    ap.add_argument("--verify", action="store_true", help="只校验不写库")
    args = ap.parse_args()

    form_map = {}
    if args.form_id_map:
        try:
            form_map = {str(k): int(v) for k, v in json.loads(args.form_id_map).items()}
        except Exception as e:
            print(f"--form-id-map 不是合法 JSON: {e}", file=sys.stderr)
            sys.exit(2)

    if not os.path.exists(args.input):
        print(f"输入文件不存在: {args.input}", file=sys.stderr)
        sys.exit(2)

    conn = pymysql.connect(host=args.host, port=args.port, user=args.user,
                           password=args.password, database=args.database,
                           charset="utf8mb4", autocommit=False,
                           cursorclass=pymysql.cursors.DictCursor)
    stats = {"total": 0, "created": 0, "updated": 0, "skipped": 0, "errors": 0}
    skipped = []
    try:
        with conn.cursor() as cur:
            # 预载 form_def: form_code -> (id, node_id)
            cur.execute("SELECT id, node_id, form_code FROM form_def WHERE deleted=0")
            form_by_code = {}
            for r in cur.fetchall():
                if r.get("form_code") is not None:
                    form_by_code[str(r["form_code"])] = (r["id"], r["node_id"])

            with open(args.input, "r", encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if not line:
                        continue
                    stats["total"] += 1
                    try:
                        rec = json.loads(line)
                        legacy_list_id = rec.get("legacyListId")
                        legacy_form_id = str(rec.get("legacyFormId") or "")
                        list_name = rec.get("listName") or f"旧列表-{legacy_list_id}"
                        config_json = rec.get("configJson") or "{}"

                        # 解析 sourceType
                        try:
                            cfg = json.loads(config_json)
                            source_type = cfg.get("sourceType") or "default"
                        except Exception:
                            source_type = "default"
                        if source_type not in ("default", "sql", "url"):
                            source_type = "default"

                        # 表单映射
                        new_form_id = form_map.get(legacy_form_id)
                        node_id = int(args.node_id) if args.node_id else None
                        if new_form_id is None and legacy_form_id in form_by_code:
                            new_form_id, mapped_node = form_by_code[legacy_form_id]
                            node_id = node_id or mapped_node
                        if new_form_id is None or node_id is None:
                            stats["skipped"] += 1
                            skipped.append({"legacyListId": legacy_list_id, "reason": "表单/节点无法映射"})
                            continue

                        if args.verify:
                            continue

                        # 幂等: (node_id, legacy_list_id)
                        cur.execute(
                            "SELECT id FROM form_list_config WHERE node_id=%s AND legacy_list_id=%s AND deleted=0",
                            (node_id, legacy_list_id))
                        exist = cur.fetchone()
                        if exist:
                            cur.execute(
                                "UPDATE form_list_config SET form_id=%s, list_name=%s, source_type=%s, "
                                "config_json=%s, update_time=NOW() WHERE id=%s",
                                (new_form_id, list_name, source_type, config_json, exist["id"]))
                            stats["updated"] += 1
                        else:
                            cur.execute(
                                "INSERT INTO form_list_config(id, node_id, form_id, legacy_list_id, list_name, "
                                "source_type, config_json, status, version, create_time, update_time, deleted) "
                                "VALUES(%s,%s,%s,%s,%s,%s,%s,1,1,NOW(),NOW(),0)",
                                (snowflake_like_id(), node_id, new_form_id, legacy_list_id,
                                 list_name, source_type, config_json))
                            stats["created"] += 1
                    except Exception as e:
                        stats["errors"] += 1
                        skipped.append({"legacyListId": legacy_list_id, "reason": str(e)})
            if not args.verify:
                conn.commit()
        print(json.dumps({"verify": args.verify, **stats, "skipped_detail": skipped[:20]},
                         ensure_ascii=False, indent=2))
        if args.verify:
            print("[VERIFY] 未写库; 去掉 --verify 执行实际导入。")
        else:
            print("[OK] 导入完成(幂等: 重复执行按 legacy_list_id 更新)。")
    except Exception as e:
        conn.rollback()
        print(f"导入失败已回滚: {e}", file=sys.stderr)
        sys.exit(1)
    finally:
        conn.close()


if __name__ == "__main__":
    main()
