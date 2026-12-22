#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 阶段10e 旧节点运行时门户配置本地幂等导入:
  读 export JSON -> 登录本地后端 -> 节点映射(oldId/nodeCode -> 新雪花 id) ->
  旧 sysMenu{topBar,accordion} 映射为新 PortalMenu[] -> runtimeConfig 字段直映 ->
  PUT /system/node-portal 按 nodeId upsert(后端 saveByNode 幂等)。

开发者: licx 2026-12。
【安全】默认 dry-run(只打印计划不写); 显式 --commit 才调用 PUT 写入本地库。
【幂等】同一 export 重复 --commit: PUT 按 nodeId 更新同一行, 菜单由源确定性生成(key 稳定), 不产生重复配置。
【映射保守原则】旧 jhtml 内部 URL 无法离线映射到新前端路由时, path 回退 /runtime/home 避免死链,
  原始 URL 保留在菜单对象 legacyUrl/remark 字段, 供后续业务二次绑定; http(s) 外链原样保留。
用法:
  python3 import_node_portal.py [export_json_path] [--commit] [--base-url http://127.0.0.1:8080/api/v1]
缺省 export_json_path 取 output 下最新 legacy_node_portal_export_*.json。
"""
import argparse
import datetime
import glob
import json
import os
import sys
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, 'output')

# 旧内部 jhtml 关键词 -> 新运行时门户内页(对齐 frontend/src/layouts/PortalLayout.vue 内置菜单)
RUNTIME_ROUTE_HINTS = [
    ('search', '/runtime/search'),
    ('message', '/runtime/message'),
    ('todo', '/runtime/todo'),
    ('workflow', '/runtime/todo'),
    ('task', '/runtime/todo'),
    ('template', '/runtime/page'),
    ('dynamic', '/runtime/page'),
    ('publish', '/runtime/page'),
    ('page', '/runtime/page'),
    ('xform', '/runtime/form'),
    ('form', '/runtime/form'),
    ('fill', '/runtime/form'),
    ('render', '/runtime/form'),
]


def opener():
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))


def request(method, path, payload=None, token=None, base='http://127.0.0.1:8080/api/v1'):
    data = json.dumps(payload, ensure_ascii=False).encode('utf-8') if payload is not None else None
    req = urllib.request.Request(base + path, data=data, method=method)
    req.add_header('Content-Type', 'application/json;charset=utf-8')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    with opener().open(req, timeout=60) as resp:
        return json.loads(resp.read().decode('utf-8'))


def login(base, user, pwd):
    j = request('POST', '/auth/login', {'username': user, 'password': pwd, 'captchaCode': '0000'}, base=base)
    if j.get('code') != 0:
        raise RuntimeError('登录失败: ' + json.dumps(j, ensure_ascii=False)[:200])
    return j['data']['tokenValue']


def map_legacy_url(url):
    """旧菜单 URL -> 新门户 path; 返回 (path, mapped, legacy_url)。"""
    u = (url or '').strip()
    if not u:
        return '/runtime/home', False, u
    if u.startswith('http://') or u.startswith('https://'):
        return u, True, u
    low = u.lower()
    for kw, route in RUNTIME_ROUTE_HINTS:
        if kw in low:
            return route, True, u
    # 无法可靠映射的旧内部 jhtml: 回退门户首页避免死链, 原始 URL 留存
    return '/runtime/home', False, u


def normalize_changelog(raw):
    """changelogInject 可能是嵌套 JSON 字符串或对象; 统一为 JSON 字符串。"""
    if raw is None or raw == '':
        return ''
    if isinstance(raw, (dict, list)):
        return json.dumps(raw, ensure_ascii=False)
    s = str(raw).strip()
    if not s:
        return ''
    try:
        return json.dumps(json.loads(s), ensure_ascii=False)
    except Exception:
        # 非合法 JSON 时原样保留(前端运行时解析失败会静默不展示, 不阻断导入)
        return s


def map_sysmenu_to_portal(sysmenu_obj, seq_start=0):
    """旧 sysMenu {topBar,accordion} -> 新 PortalMenu[] (扁平、可渲染、key 稳定)。"""
    menus = []
    seq = seq_start

    def add_button(btn, group_title=''):
        nonlocal seq
        if not isinstance(btn, dict):
            return
        title = (btn.get('text') or '').strip()
        if not title:
            return
        path, mapped, legacy = map_legacy_url(btn.get('url'))
        seq += 1
        remark_parts = []
        if group_title:
            remark_parts.append('旧分组:' + group_title)
        if btn.get('comment'):
            remark_parts.append(str(btn.get('comment')))
        if not mapped and legacy:
            remark_parts.append('旧URL待业务绑定:' + legacy)
        item = {
            'key': f'legacy-{seq}',
            'title': title,
            'icon': 'Menu',
            'path': path,
        }
        if legacy and legacy != path:
            item['legacyUrl'] = legacy
        if remark_parts:
            item['remark'] = '; '.join(remark_parts)
        menus.append(item)

    top = sysmenu_obj.get('topBar') if isinstance(sysmenu_obj, dict) else None
    if isinstance(top, dict) and isinstance(top.get('buttons'), list):
        for b in top['buttons']:
            add_button(b, '顶部栏')
    accordion = sysmenu_obj.get('accordion') if isinstance(sysmenu_obj, dict) else None
    if isinstance(accordion, list):
        for acc in accordion:
            if not isinstance(acc, dict):
                continue
            gtitle = (acc.get('title') or '').strip()
            buttons = acc.get('buttons')
            if isinstance(buttons, list):
                for b in buttons:
                    add_button(b, gtitle)
    return menus


def main():
    ap = argparse.ArgumentParser(description='旧节点门户配置幂等导入到 node_portal_config')
    ap.add_argument('source', nargs='?', help='export JSON 路径; 缺省取 output 最新')
    ap.add_argument('--commit', action='store_true', help='真正写入; 默认 dry-run')
    ap.add_argument('--base-url', default='http://127.0.0.1:8080/api/v1')
    ap.add_argument('--user', default='admin')
    ap.add_argument('--pwd', default='Admin@123')
    args = ap.parse_args()

    if args.source:
        src = args.source
    else:
        files = sorted(glob.glob(os.path.join(OUT_DIR, 'legacy_node_portal_export_*.json')))
        if not files:
            raise SystemExit('未找到导出文件, 请先运行 export_legacy_node_portal.py')
        src = files[-1]
    print('source:', src, '| mode:', 'COMMIT' if args.commit else 'DRY-RUN')
    payload = json.load(open(src, encoding='utf-8'))
    items = payload.get('items', [])

    token = login(args.base_url, args.user, args.pwd)
    print('login ok')

    # 节点映射: nodeCode / oldId -> 新 sys_node
    page = request('GET', '/system/nodes/page?pageNum=1&pageSize=500', token=token, base=args.base_url)
    records = (page.get('data') or {}).get('records', [])
    code_map = {}
    for r in records:
        for k in (str(r.get('nodeCode')) if r.get('nodeCode') is not None else None,
                  str(r.get('oldId')) if r.get('oldId') is not None else None):
            if k:
                code_map[k] = r
    print(f'loaded {len(records)} nodes, map keys={len(code_map)}')

    # 按旧节点聚合
    grouped = {}
    for it in items:
        grouped.setdefault(str(it['legacyNodeId']), []).append(it)

    details = []
    inserted = updated = skipped = 0
    for legacy_node_id, group in grouped.items():
        node = code_map.get(legacy_node_id)
        if not node:
            skipped += 1
            details.append({'legacyNodeId': legacy_node_id, 'action': 'skipped',
                            'reason': '新库未找到 nodeCode/oldId 匹配节点(不臆造雪花ID)'})
            continue
        new_node_id = str(node['id'])
        node_code = node.get('nodeCode')

        # 合并 sysMenu(多条取并集, 按 title+path 去重); runtimeConfig 后者覆盖
        menus = []
        seen_menu = set()
        runtime = {}
        for it in group:
            if it.get('kind') == 'sysMenu' and isinstance(it.get('parsed'), dict):
                for m in map_sysmenu_to_portal(it['parsed'], len(menus)):
                    dedup_key = (m['title'], m['path'])
                    if dedup_key in seen_menu:
                        continue
                    seen_menu.add(dedup_key)
                    menus.append(m)
            elif it.get('kind') == 'runtimeConfig' and isinstance(it.get('parsed'), dict):
                runtime = it['parsed']  # 后者覆盖

        body = {
            'nodeId': new_node_id,
            'nodeCode': node_code,
            'menuJson': json.dumps(menus, ensure_ascii=False),
            'welcomeUrl': runtime.get('welcomeUrl') or '',
            'headInject': runtime.get('headInject') or '',
            'bodyInject': runtime.get('bodyInject') or '',
            'changelogJson': normalize_changelog(runtime.get('changelogInject')),
            'status': 0,
            'remark': '阶段10e 旧节点门户配置迁移(import_node_portal.py)',
        }

        # 判断 insert/update(GET 无副作用)
        action = 'planned'
        if args.commit:
            try:
                got = request('GET', f'/system/node-portal/{new_node_id}', token=token, base=args.base_url)
                exists = bool(got.get('data'))
                action = 'update' if exists else 'insert'
                request('PUT', '/system/node-portal', body, token=token, base=args.base_url)
                if action == 'insert':
                    inserted += 1
                else:
                    updated += 1
            except Exception as e:
                action = 'error'
                details.append({'legacyNodeId': legacy_node_id, 'newNodeId': new_node_id,
                                'action': 'error', 'error': str(e)[:200]})
                continue
        else:
            action = 'planned'

        details.append({
            'legacyNodeId': legacy_node_id,
            'newNodeId': new_node_id,
            'nodeCode': node_code,
            'action': action,
            'menuCount': len(menus),
            'welcomeUrl': body['welcomeUrl'],
            'hasHeadInject': bool(body['headInject']),
            'hasBodyInject': bool(body['bodyInject']),
            'hasChangelog': bool(body['changelogJson']),
            'menuSample': [m['title'] for m in menus[:5]],
        })

    result = {
        'time': datetime.datetime.now().isoformat(timespec='seconds'),
        'source': os.path.basename(src),
        'dryRun': not args.commit,
        'totalLegacyNodes': len(grouped),
        'inserted': inserted,
        'updated': updated,
        'skipped': skipped,
        'details': details,
    }
    out_path = os.path.join(OUT_DIR, 'import_node_portal_result_' +
                            datetime.datetime.now().strftime('%Y%m%d%H%M%S') + '.json')
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    print(json.dumps({k: v for k, v in result.items() if k != 'details'}, ensure_ascii=False))
    print('result ->', out_path)
    if not args.commit:
        print('DRY-RUN 未写入; 确认计划无误后追加 --commit 执行幂等导入。')


if __name__ == '__main__':
    main()
