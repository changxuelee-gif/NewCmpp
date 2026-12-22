#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""阶段18 老 Action 域 -> 新 Controller 候选 粗粒度覆盖比对(客观线索, 语义由报告复核)。"""
import csv, os, collections, re
OUT = "/Users/licx/Documents/workplace/cmppcode/cmpp-new/docs/阶段18-审计清单"

# 老 FTL 端点按 action 聚合
old = collections.defaultdict(set)
old_cnt = collections.Counter()
with open(os.path.join(OUT, "old_ftl_endpoints.csv"), encoding="utf-8-sig") as f:
    for row in csv.DictReader(f):
        a = (row["action"] or "").split("/")[-1].strip()
        if not a: continue
        old[a].add(row["method"] or "(execute)")
        old_cnt[a] += 1

# 新 Controller 路由文本(类名+路径)
new_text = []
with open(os.path.join(OUT, "new_controller_endpoints.csv"), encoding="utf-8-sig") as f:
    for row in csv.DictReader(f):
        new_text.append((row["controller"], row["http_method"], row["path"].lower()))
new_blob = "\n".join(f"{c} {p}" for c, _, p in new_text).lower()

# 老 action 名 -> 新系统关键词候选(别名映射, 覆盖命名差异)
ALIAS = {
    "authority": ["auth", "user", "role", "menu", "group", "permission", "login"],
    "xform": ["form"], "xformaction": ["form"], "xlist": ["xlist", "formlist", "runtime"],
    "listconfig": ["formlist", "xlist", "form"], "script": ["script"], "scriptdebug": ["script"],
    "scriptthread": ["script"], "scripttree": ["script"], "rtmgr": ["portal", "node-portal", "runtime"],
    "developmgr": ["node-portal", "portal", "node"], "node": ["node"], "message": ["message"],
    "online": ["online"], "resource": ["resource"], "filemgr": ["resource"], "foldermgr": ["resource"],
    "fileupload": ["resource", "upload"], "imgupload": ["resource", "upload"], "ckupload": ["resource", "upload"],
    "source": ["subscription", "source"], "interface": ["openapi", "interface"], "interface_mgr": ["openapi"],
    "dataprovider": ["dataprovider", "runtimecompat"], "proxy": ["proxy", "runtimecompat"],
    "monitor": ["monitor", "metric"], "task": ["schedule", "task"], "workflow": ["workflow"],
    "workflowmgr": ["workflow"], "workflowstatus": ["workflow"], "dynamic": ["publish", "page"],
    "dynamic2": ["publish", "page"], "data": ["content", "form", "publish"], "template": ["template", "publish"],
    "tplform": ["template", "form"], "templatectr": ["template"], "search": ["search"],
    "newsearch": ["search"], "debuglog": ["operlog", "loginlog"], "tablebak": ["form"],
    "version": ["version"], "random": ["captcha", "auth"], "lark": [], "idx": [], "logic": [],
    "adapter": ["adapter", "openapi"], "sysdoc": ["openapi"], "pause-resumeupload": ["resource"],
    "intelliimagecut": ["resource"], "loginauth": ["auth", "login"], "ckuploadaction": ["resource"],
}

rows = []
for a, methods in sorted(old.items(), key=lambda kv: -old_cnt[kv[0]]):
    key = a.lower()
    kws = ALIAS.get(key, [key])
    hits = []
    for c, verb, p in new_text:
        cl = c.lower()
        if any(k and (k in cl or k in p) for k in kws):
            hits.append(f"{c}:{verb} {p}")
    # 去重保序
    seen=set(); hits=[h for h in hits if not (h in seen or seen.add(h))]
    status = "有候选" if hits else "无候选"
    rows.append([a, old_cnt[a], ";".join(sorted(methods)[:12]), status, len(hits), " | ".join(hits[:6])])

with open(os.path.join(OUT, "coverage_action_matrix.csv"), "w", newline="", encoding="utf-8-sig") as f:
    w = csv.writer(f); w.writerow(["old_action", "ftl_refs", "methods", "status", "candidate_count", "new_candidates"]); w.writerows(rows)

no_cand = [r for r in rows if r[3] == "无候选"]
print("OLD_ACTIONS_IN_FTL:", len(rows))
print("WITH_CANDIDATE:", sum(1 for r in rows if r[3]=="有候选"))
print("NO_CANDIDATE:", len(no_cand))
print("--- 无新系统候选的老 action 域(需人工判定 裁剪/外部/待补) ---")
for r in no_cand:
    print(f"  {r[0]:24s} refs={r[1]:3d} methods={r[2][:80]}")
print("OUT:", os.path.join(OUT, "coverage_action_matrix.csv"))
