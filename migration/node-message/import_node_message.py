#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 阶段9b-1 本地幂等导入:
  读 export JSON -> 登录本地后端 -> POST /system/nodes/import -> POST /messages/import
幂等键: 节点按 oldId(其次 nodeCode), 消息按 legacyId。
节点先导入, 再用 nodeCode(=旧节点id) 建立 旧nodeid -> 新 sys_node.id 映射, 供消息关联。
开发者: licx 2026-12。
用法: python3 import_node_message.py [export_json_path]   # 缺省取 output 下最新导出
"""
import json
import os
import sys
import glob
import datetime
import urllib.request

BASE = 'http://127.0.0.1:8080/api/v1'
USER = 'admin'
PWD = 'Admin@123'
HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, 'output')


def _opener():
    # 绕过本机代理, 直连 127.0.0.1
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))


def _request(method, path, payload=None, token=None):
    data = json.dumps(payload, ensure_ascii=False).encode('utf-8') if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header('Content-Type', 'application/json;charset=utf-8')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    with _opener().open(req, timeout=120) as resp:
        return json.loads(resp.read().decode('utf-8'))


def login():
    j = _request('POST', '/auth/login', {'username': USER, 'password': PWD, 'captchaCode': '0000'})
    return j['data']['tokenValue']


def iso(sec):
    """旧秒级时间戳 -> 本地时间字符串。
    注意: 后端全局 Jackson 对 LocalDateTime 使用 yyyy-MM-dd HH:mm:ss(空格) 反序列化,
    不能用 ISO 'T' 分隔, 否则 index 10 解析失败返回 400。"""
    if sec is None:
        return None
    return datetime.datetime.fromtimestamp(int(sec)).strftime('%Y-%m-%d %H:%M:%S')


def main():
    if len(sys.argv) > 1:
        src = sys.argv[1]
    else:
        files = sorted(glob.glob(os.path.join(OUT_DIR, 'legacy_node_message_export_*.json')))
        if not files:
            raise SystemExit('未找到导出文件, 请先运行 export_legacy_node_message.py')
        src = files[-1]
    print('source:', src)
    payload = json.load(open(src, encoding='utf-8'))
    token = login()
    print('login ok')

    # 1) 节点: 旧 cmpp_node -> SysNode 导入 DTO
    node_items = []
    for n in payload['nodes']:
        node_items.append({
            'oldId': int(n['id']),
            'nodeCode': str(n['id']),
            'nodeName': n['name'],
            'remoteJson': n.get('remote'),
            'masterDbJson': n.get('masterdb'),
            'slaveDbJson': n.get('slavedb'),
            'publicSearchJson': n.get('publicsearch'),
            'privateSearchJson': n.get('privatesearch'),
            'nosqlJson': n.get('nosql'),
            'envJson': n.get('env')
        })
    nodes_result = _request('POST', '/system/nodes/import', {'items': node_items}, token)
    print('nodes import:', nodes_result.get('data'))

    # 2) 建立 nodeCode(=旧id) -> 新 sys_node 记录 映射
    page = _request('GET', '/system/nodes/page?pageNum=1&pageSize=200', token=token)
    records = page['data']['records']
    code_map = {str(r.get('nodeCode')): r for r in records if r.get('nodeCode') is not None}

    # 3) 消息: 旧 cmpp_message -> PlatformMessage, 关联新节点
    msg_items = []
    for m in payload['messages']:
        old_node = int(m['nodeid'])
        target = code_map.get(str(old_node))
        msg_items.append({
            'legacyId': int(m['id']),
            'title': m['title'],
            'content': m.get('content'),
            'oldNodeId': old_node,
            'nodeId': target['id'] if target else None,
            'nodeName': target.get('nodeName') if target else None,
            'creator': m.get('creator'),
            'createTime': iso(m.get('createdate')),
            'expireTime': iso(m.get('enddate')),
            'status': 0,
            'source': 'legacy'
        })
    messages_result = _request('POST', '/messages/import', {'items': msg_items}, token)
    print('messages import:', messages_result.get('data'))

    result = {
        'time': datetime.datetime.now().isoformat(timespec='seconds'),
        'source': os.path.basename(src),
        'nodesResult': nodes_result.get('data'),
        'messagesResult': messages_result.get('data')
    }
    out_path = os.path.join(OUT_DIR, 'import_node_message_result_' + datetime.datetime.now().strftime('%Y%m%d%H%M%S') + '.json')
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    print('result ->', out_path)


if __name__ == '__main__':
    main()
