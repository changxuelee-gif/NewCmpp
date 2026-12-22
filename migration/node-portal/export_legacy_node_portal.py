#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 阶段10e 旧节点运行时门户配置只读导出: sysMenu / runtimeConfig
开发者: licx 2026-12 全新重构。

【旧系统实证(2026-12 只读核查, 不凭记忆)】
1. 旧 RuntimeMgrAction/DevelopMgrAction 通过 ScriptService.open(nodeId, ScriptType.sysMenu|runtimeConfig, nodeId+"")
   读取节点级运行时菜单与运行时配置; 保存走 ScriptService.save(...)。
2. ScriptService 物理存储有两种模式:
   - 文件模式(默认): {script_dir}/{nodeId}/{sysMenu|runtimeConfig}/{bizId}/ 下版本化文件,
     文件名形如 {ids}_{时间戳}_{user}_{release|debug}; 旧 getLatestScript(stateType=5) 优先 release/最新。
   - MongoDB 模式(可选): mongoDBClientService.getState()==1 时存 Mongo(本脚本暂不实现 Mongo 源, 见 README 边界)。
3. 旧生产 fmdb.cmpp_script 表实测仅 44 行 common.* 公共函数元数据(列 id,name,nodeid,creator,createdate,intro),
   无 type/bizid 列, 也无 sysMenu/runtimeConfig/welcomeUrl/topBar 数据; 故 DB 源仅作兜底, 主源为旧服务器文件仓库。
4. 旧 sysMenu 结构(SysMenuPlugin 实证): {"topBar":{"buttons":[{text,url,comment,blank}]},
   "accordion":[{"title","comment","buttons":[{text,url,comment,blank}]}]}
   旧 runtimeConfig 结构(RuntimeMgrAction 实证): {"welcomeUrl","headInject","bodyInject","changelogInject"},
   其中 changelogInject 本身是嵌套 JSON 字符串 {"changelog":[{"changeDate","changeDetail":[{"title",...}]}]}。

【红线】DB 源仅 SELECT/SHOW, 绝不写旧生产 RDS; 文件源只读扫描。
【用法】
  python3 export_legacy_node_portal.py                         # 默认连旧库(兜底) + 读环境变量 CMPP_LEGACY_SCRIPT_DIR
  python3 export_legacy_node_portal.py --script-dir /data/cmpp_script
  python3 export_legacy_node_portal.py --no-db --script-dir /data/cmpp_script
输出: output/legacy_node_portal_export_<时间戳>.json (含 items 与 stats)
"""
import argparse
import datetime
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, 'output')

# 旧生产库(只读)。口令曾明文, 建议后续轮换; 本脚本仅 SELECT。
RDS = dict(
    host='rm-<LEGACY_RDS_HOST>.mysql.rds.aliyuncs.com',
    port=3306, user='<LEGACY_DB_USER>', password='CHANGE_ME_LEGACY_DB_PASSWORD',
    database='fmdb', charset='utf8mb4', connect_timeout=10, read_timeout=20
)

KINDS = ('sysMenu', 'runtimeConfig')
# 文件名中提取 13 位毫秒时间戳(旧脚本文件名 {ids}_{yyyyMMddHHmmss 或毫秒}_{user}_{state})
TS_RE = re.compile(r'(20\d{2}[-_]?\d{2}[-_]?\d{2}[_-]?\d{2}[-_]?\d{2}[-_]?\d{2}|\d{13})')


def parse_json_lenient(text):
    """宽松解析旧脚本正文: 先直接 json.loads, 失败则尝试截取首个 { 到末个 }。"""
    if text is None:
        return None, 'empty'
    s = text.strip()
    if not s:
        return None, 'empty'
    try:
        return json.loads(s), None
    except Exception:
        pass
    l, r = s.find('{'), s.rfind('}')
    if l >= 0 and r > l:
        try:
            return json.loads(s[l:r + 1]), None
        except Exception as e:
            return None, f'json_parse_error: {e}'
    return None, 'not_json'


def file_version_key(fname):
    """复刻旧版本选取: 优先 release(非 debug), 再按文件名时间戳/修改时间取最新。"""
    is_debug = 'debug' in fname.lower()
    ts = 0
    m = TS_RE.search(fname)
    if m:
        token = m.group(1)
        digits = re.sub(r'\D', '', token)
        if len(digits) == 14:  # yyyyMMddHHmmss -> 秒
            try:
                ts = int(datetime.datetime.strptime(digits, '%Y%m%d%H%M%S').timestamp()) * 1000
            except Exception:
                ts = 0
        elif len(digits) == 13:
            ts = int(digits)
    return (0 if not is_debug else 1, ts)


def pick_latest_file(files):
    """从一个 bizId 目录的文件列表中选最新 release 文件; 无 release 则取最新 debug。"""
    candidates = [f for f in files if os.path.isfile(f)]
    if not candidates:
        return None
    candidates.sort(key=lambda f: (file_version_key(os.path.basename(f))[0],
                                   file_version_key(os.path.basename(f))[1],
                                   os.path.getmtime(f)))
    # sort 升序: 先 release(0) 后 debug(1), 组内时间升序; 取最后一个即 release 最新, 若无 release 则 debug 最新
    return candidates[-1]


def scan_file_source(script_dir, stats):
    """扫描旧 ScriptService 文件仓库: {script_dir}/{nodeId}/{kind}/{bizId}/*。"""
    items = []
    if not script_dir:
        stats['file'] = {'enabled': False, 'reason': '未提供 --script-dir / CMPP_LEGACY_SCRIPT_DIR'}
        return items
    if not os.path.isdir(script_dir):
        stats['file'] = {'enabled': True, 'scriptDir': script_dir, 'error': '目录不存在'}
        return items
    scanned_dirs = 0
    for node_id in sorted(os.listdir(script_dir)):
        node_path = os.path.join(script_dir, node_id)
        if not os.path.isdir(node_path) or not node_id.isdigit():
            continue
        for kind in KINDS:
            kind_path = os.path.join(node_path, kind)
            if not os.path.isdir(kind_path):
                continue
            for biz_id in sorted(os.listdir(kind_path)):
                biz_path = os.path.join(kind_path, biz_id)
                if not os.path.isdir(biz_path):
                    # 兼容极少数直接以文件存放的情况
                    if os.path.isfile(biz_path):
                        files = [biz_path]
                    else:
                        continue
                else:
                    files = [os.path.join(biz_path, f) for f in os.listdir(biz_path)]
                latest = pick_latest_file(files)
                if not latest:
                    continue
                scanned_dirs += 1
                try:
                    with open(latest, 'r', encoding='utf-8', errors='replace') as fh:
                        raw = fh.read()
                except Exception as e:
                    items.append({'legacyNodeId': node_id, 'source': 'file', 'kind': kind,
                                  'bizId': biz_id, 'sourcePath': latest, 'raw': None,
                                  'parsed': None, 'parseError': f'read_error: {e}'})
                    continue
                parsed, err = parse_json_lenient(raw)
                items.append({
                    'legacyNodeId': node_id,
                    'source': 'file',
                    'kind': kind,
                    'bizId': biz_id,
                    'sourcePath': latest,
                    'fileName': os.path.basename(latest),
                    'raw': raw,
                    'parsed': parsed,
                    'parseError': err
                })
    stats['file'] = {'enabled': True, 'scriptDir': script_dir, 'scannedBizDirs': scanned_dirs,
                     'found': len(items)}
    return items


def scan_db_source(stats):
    """DB 兜底: 旧 fmdb.cmpp_script 表无 type 列, 按 name/intro 宽松匹配 sysMenu/runtimeConfig。"""
    items = []
    try:
        import pymysql
    except ImportError:
        stats['db'] = {'enabled': False, 'reason': 'pymysql 未安装'}
        return items
    conn = None
    try:
        conn = pymysql.connect(**RDS)
        with conn.cursor(pymysql.cursors.DictCursor) as cur:
            # 实证表结构: id,name,nodeid,creator,createdate,intro
            cur.execute(
                "SELECT id,name,nodeid,intro FROM cmpp_script "
                "WHERE name IN ('sysMenu','runtimeConfig') "
                "OR intro LIKE '%welcomeUrl%' OR intro LIKE '%topBar%' "
                "OR intro LIKE '%changelogInject%' OR intro LIKE '%accordion%'"
            )
            rows = cur.fetchall()
        for r in rows:
            kind = 'sysMenu' if ('topBar' in (r.get('intro') or '') or 'accordion' in (r.get('intro') or '')) else 'runtimeConfig'
            parsed, err = parse_json_lenient(r.get('intro'))
            items.append({
                'legacyNodeId': str(r.get('nodeid')),
                'source': 'db',
                'kind': kind,
                'bizId': str(r.get('id')),
                'scriptName': r.get('name'),
                'sourcePath': f"fmdb.cmpp_script.id={r.get('id')}",
                'raw': r.get('intro'),
                'parsed': parsed,
                'parseError': err
            })
        stats['db'] = {'enabled': True, 'matchedRows': len(rows)}
    except Exception as e:
        # 网络/权限失败不致命: 文件源仍可独立产出
        stats['db'] = {'enabled': True, 'error': f'{type(e).__name__}: {str(e)[:180]}'}
    finally:
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass
    return items


def main():
    ap = argparse.ArgumentParser(description='旧节点运行时门户配置(sysMenu/runtimeConfig)只读导出')
    ap.add_argument('--script-dir', default=os.environ.get('CMPP_LEGACY_SCRIPT_DIR', ''),
                    help='旧 ScriptService 文件仓库根目录(含 {nodeId}/{sysMenu|runtimeConfig}/...); 也可用环境变量 CMPP_LEGACY_SCRIPT_DIR')
    ap.add_argument('--no-db', action='store_true', help='跳过旧生产 DB 兜底扫描')
    args = ap.parse_args()

    os.makedirs(OUT_DIR, exist_ok=True)
    stats = {'exportTime': datetime.datetime.now().isoformat(timespec='seconds'),
             'source': 'legacy-fmdb + legacy-script-file-repo', 'db': {}, 'file': {}}

    items = []
    if not args.no_db:
        items.extend(scan_db_source(stats))
    else:
        stats['db'] = {'enabled': False, 'reason': '--no-db'}
    items.extend(scan_file_source(args.script_dir, stats))

    # 去重: 同 (legacyNodeId,kind,bizId,sourcePath) 保留一条
    seen = set()
    deduped = []
    for it in items:
        key = (it['legacyNodeId'], it['kind'], it.get('bizId'), it.get('sourcePath'))
        if key in seen:
            continue
        seen.add(key)
        deduped.append(it)

    stats['totalItems'] = len(deduped)
    stats['sysMenu'] = sum(1 for i in deduped if i['kind'] == 'sysMenu')
    stats['runtimeConfig'] = sum(1 for i in deduped if i['kind'] == 'runtimeConfig')
    stats['parseFailed'] = sum(1 for i in deduped if i.get('parseError'))

    ts = datetime.datetime.now().strftime('%Y%m%d%H%M%S')
    out_path = os.path.join(OUT_DIR, f'legacy_node_portal_export_{ts}.json')
    payload = {'exportTime': stats['exportTime'], 'stats': stats, 'items': deduped}
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)
    print(f"items={len(deduped)} (sysMenu={stats['sysMenu']}, runtimeConfig={stats['runtimeConfig']}, "
          f"parseFailed={stats['parseFailed']}) -> {out_path} ({os.path.getsize(out_path)} bytes)")
    print('stats:', json.dumps(stats, ensure_ascii=False))
    if not deduped:
        print('NOTE: 未发现旧节点门户配置源数据。旧生产 cmpp_script 表仅公共脚本元数据, '
              '节点级 sysMenu/runtimeConfig 通常在旧服务器 script_dir 文件仓库或 Mongo; '
              '请用 --script-dir 指定旧服务器脚本目录后重跑。本导出仍可作为空源基线与导入器联调。')


if __name__ == '__main__':
    main()
