#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 阶段9b-1 旧库只读导出: cmpp_node(11) + cmpp_message(9)
开发者: licx 2026-12 全新重构。
红线: 仅 SELECT/SHOW, 绝不写旧生产 RDS。
输出: migration/node-message/output/legacy_node_message_export_<时间戳>.json
"""
import json
import os
import datetime

import pymysql

# 旧生产库(只读)。口令曾明文, 建议后续轮换; 本脚本仅 SELECT。
RDS = dict(
    host='rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com',
    port=3306, user='<LEGACY_DB_USER>', password='CHANGE_ME_LEGACY_DB_PASSWORD',
    database='fmdb', charset='utf8mb4', connect_timeout=10
)
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'output')


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    conn = pymysql.connect(**RDS)
    try:
        with conn.cursor(pymysql.cursors.DictCursor) as cur:
            # 旧节点: 业务节点编码 + 七段部署/环境 JSON
            cur.execute(
                "SELECT id,name,remote,masterdb,slavedb,publicsearch,privatesearch,nosql,env "
                "FROM cmpp_node ORDER BY id"
            )
            nodes = cur.fetchall()
            # 旧站内消息: 秒级 createdate/enddate
            cur.execute(
                "SELECT id,title,nodeid,creator,createdate,enddate,content "
                "FROM cmpp_message ORDER BY id"
            )
            messages = cur.fetchall()
    finally:
        conn.close()

    ts = datetime.datetime.now().strftime('%Y%m%d%H%M%S')
    out_path = os.path.join(OUT_DIR, f'legacy_node_message_export_{ts}.json')
    payload = {
        'exportTime': datetime.datetime.now().isoformat(timespec='seconds'),
        'source': 'fmdb',
        'nodes': nodes,
        'messages': messages
    }
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump(payload, f, ensure_ascii=False, indent=2, default=str)
    print(f'nodes={len(nodes)} messages={len(messages)} -> {out_path} ({os.path.getsize(out_path)} bytes)')


if __name__ == '__main__':
    main()
