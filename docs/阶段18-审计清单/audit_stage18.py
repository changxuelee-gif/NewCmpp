#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段18 全量操作链客观审计(只读): 提取老系统 Action 方法 / FTL 端点引用 / 新系统 Controller 路由。
开发者 licx 2026-12。输出到 cmpp-new/docs/阶段18-审计清单/。
仅做客观提取, 不做语义判定; 语义覆盖矩阵由后续人工/LLM 复核补充。
"""
import os, re, csv, glob, collections

ROOT = "/Users/licx/Documents/workplace/cmppcode"
OLD_WEB = os.path.join(ROOT, "cmpp_web/src/main/webapp")
OLD_JAVA = os.path.join(ROOT, "cmpp_web/src/main/java")
NEW = os.path.join(ROOT, "cmpp-new")
OUT = os.path.join(NEW, "docs/阶段18-审计清单")
os.makedirs(OUT, exist_ok=True)

def read(p):
    try:
        with open(p, "r", encoding="utf-8", errors="ignore") as f:
            return f.read()
    except Exception:
        return ""

# ---------- 1. 老 Action 类 + public 方法 ----------
action_rows = []
method_re = re.compile(r"public\s+(?:static\s+)?(?:final\s+)?(?:[\w$<>?,.\[\]\s]+?)\s+([a-zA-Z_]\w*)\s*\(")
for p in glob.glob(os.path.join(OLD_JAVA, "**", "*.java"), recursive=True):
    txt = read(p)
    mcls = re.search(r"public\s+class\s+(\w+)", txt)
    cls = mcls.group(1) if mcls else os.path.basename(p)[:-5]
    pkg = ""
    mpkg = re.search(r"package\s+([\w.]+);", txt)
    if mpkg: pkg = mpkg.group(1)
    methods = []
    for mm in method_re.finditer(txt):
        name = mm.group(1)
        if name in ("class", "interface", "enum", "new", "return", "if", "for", "while", "switch", "catch"):
            continue
        if name == cls:  # 构造器
            continue
        if re.match(r"^(get|set|is)[A-Z]", name):  # getter/setter
            continue
        methods.append(name)
    # 去重保序
    seen = set(); methods = [x for x in methods if not (x in seen or seen.add(x))]
    for mn in methods:
        action_rows.append([cls, pkg, mn])

with open(os.path.join(OUT, "old_action_methods.csv"), "w", newline="", encoding="utf-8-sig") as f:
    w = csv.writer(f); w.writerow(["action_class", "package", "public_method"]); w.writerows(action_rows)

# ---------- 2. 老 FTL/JSP 中引用的 .jhtml 端点 ----------
ep_re = re.compile(r"([A-Za-z0-9_/\-]+?)(?:!([A-Za-z0-9_]+))?\.jhtml")
ftl_rows = []
ep_counter = collections.Counter()
for p in glob.glob(os.path.join(OLD_WEB, "**", "*.ftl"), recursive=True) + \
          glob.glob(os.path.join(OLD_WEB, "**", "*.jsp"), recursive=True):
    rel = os.path.relpath(p, OLD_WEB)
    txt = read(p)
    for mm in ep_re.finditer(txt):
        action = mm.group(1).lstrip("./")
        method = mm.group(2) or ""
        # 去掉路径前缀里的目录, 保留最后一段 action 名
        action_short = action.split("/")[-1]
        ftl_rows.append([rel, action, action_short, method])
        ep_counter[f"{action_short}!{method}" if method else action_short] += 1

with open(os.path.join(OUT, "old_ftl_endpoints.csv"), "w", newline="", encoding="utf-8-sig") as f:
    w = csv.writer(f); w.writerow(["ftl_file", "endpoint_path", "action", "method"]); w.writerows(ftl_rows)

# ---------- 3. 新系统 Controller 路由 ----------
new_rows = []
map_re = re.compile(r"@(RequestMapping|GetMapping|PostMapping|PutMapping|DeleteMapping)\s*\(\s*(?:value\s*=\s*)?[{\"]([^\"}]+)[\"}]")
for p in glob.glob(os.path.join(NEW, "**", "controller", "**", "*.java"), recursive=True) + \
          glob.glob(os.path.join(NEW, "**", "controller", "*.java"), recursive=True):
    txt = read(p)
    cls = os.path.basename(p)[:-5]
    # 类级 @RequestMapping
    base = ""
    mbase = re.search(r"@RequestMapping\s*\(\s*(?:value\s*=\s*)?[{\"]([^\"}]+)[\"}]", txt)
    if mbase: base = mbase.group(1)
    for mm in map_re.finditer(txt):
        verb = mm.group(1).replace("Mapping", "").upper()
        path = mm.group(2)
        full = (base.rstrip("/") + "/" + path.lstrip("/")) if path else base
        new_rows.append([cls, verb, full])

with open(os.path.join(OUT, "new_controller_endpoints.csv"), "w", newline="", encoding="utf-8-sig") as f:
    w = csv.writer(f); w.writerow(["controller", "http_method", "path"]); w.writerows(new_rows)

# ---------- 汇总 ----------
print("OLD_ACTION_CLASSES:", len(set(r[0] for r in action_rows)))
print("OLD_ACTION_METHOD_ROWS:", len(action_rows))
print("OLD_FTL_FILES_SCANNED:", len(set(r[0] for r in ftl_rows)))
print("OLD_FTL_ENDPOINT_REFS:", len(ftl_rows))
print("OLD_DISTINCT_ENDPOINTS:", len(ep_counter))
print("NEW_CONTROLLERS:", len(set(r[0] for r in new_rows)))
print("NEW_ENDPOINT_ROWS:", len(new_rows))
print("OUT_DIR:", OUT)
# 老系统最常被引用的 30 个端点
print("TOP_OLD_ENDPOINTS:")
for ep, c in ep_counter.most_common(30):
    print(f"  {c:4d}  {ep}")
