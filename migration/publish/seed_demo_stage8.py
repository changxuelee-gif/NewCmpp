#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
阶段8 演示数据种子(可重复执行)
============================
开发者: licx 2026-12
通过后端 API 创建 2 个 FreeMarker 演示模板 + 2 个已发布页面, 并匿名访问产生 PV/缓存日志,
供浏览器截图与前台效果演示。重复执行先按 demo8_ 前缀物理清理。
用法:
  CMPP_DB_PASSWORD=本地MySQL口令 python3 seed_demo_stage8.py
  连接参数 CMPP_DB_HOST/PORT/USER/PASSWORD/NAME 均可用环境变量覆盖，
  默认连 127.0.0.1:3306/cmpp_new（仅本地演示，生产勿用默认口令）。
"""
import json
import os
import urllib.request
import pymysql

BASE = "http://127.0.0.1:8080"
USER, PWD = "admin", "Admin@123"


def opener():
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))


def api(method, path, body=None, token=None):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with opener().open(req, timeout=60) as resp:
        return json.loads(resp.read().decode("utf-8"))


def anon_get(path):
    req = urllib.request.Request(BASE + path)
    try:
        with opener().open(req, timeout=30) as resp:
            return resp.status
    except Exception as e:
        return getattr(e, "code", 0)


HOME_TPL = """<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${env.pageName}</title>
<style>
*{box-sizing:border-box}body{margin:0;font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;background:linear-gradient(135deg,#0b1220,#1e3a8a);color:#e2e8f0;min-height:100vh}
.hero{padding:60px 24px 40px;text-align:center;background:radial-gradient(circle at 50% 0%,rgba(56,189,248,.28),transparent 62%)}
.hero h1{font-size:38px;margin:0 0 14px;background:linear-gradient(90deg,#7dd3fc,#60a5fa);-webkit-background-clip:text;background-clip:text;color:transparent}
.hero p{color:#94a3b8;margin:0}.badges{margin-top:18px}
.badge{display:inline-block;background:rgba(56,189,248,.14);color:#7dd3fc;border:1px solid rgba(125,211,252,.25);border-radius:999px;padding:3px 12px;font-size:12px;margin:4px}
.wrap{max-width:980px;margin:0 auto;padding:10px 24px 60px}
.card{background:rgba(255,255,255,.06);border:1px solid rgba(148,163,184,.22);border-radius:16px;padding:22px 24px;margin:16px 0;backdrop-filter:blur(8px)}
.card h3{margin:0 0 10px;color:#7dd3fc;font-size:18px}.card p{color:#cbd5e1;line-height:1.8;margin:6px 0}
.flow{display:flex;gap:10px;flex-wrap:wrap;margin-top:10px}.step{flex:1;min-width:150px;background:rgba(15,23,42,.5);border-radius:12px;padding:14px;text-align:center;font-size:13px;color:#bae6fd}
.step b{display:block;font-size:15px;color:#fff;margin-bottom:4px}
</style></head><body>
<div class="hero"><h1>${env.pageName}</h1><p>CMPP 动态发布运行时 · FreeMarker 统一渲染管线 · 阶段8 演示</p>
<div class="badges"><span class="badge">页面编码 ${env.pageCode}</span><span class="badge">节点 ${env.nodeId}</span><span class="badge">渲染时间 ${env.time}</span></div></div>
<div class="wrap">
<div class="card"><h3>统一渲染管线</h3><p>URL/编码匹配已发布 page_def → 装配数据池(请求参数 + env 上下文 + 内置内容 + 阶段7 数据池脚本) → 取绑定 FreeMarker 模板渲染 → 本地 TTL 缓存 → 访问日志落库。</p>
<div class="flow"><div class="step"><b>1 匹配</b>page_code / page_url</div><div class="step"><b>2 数据池</b>脚本 + 内置内容</div><div class="step"><b>3 渲染</b>FreeMarker</div><div class="step"><b>4 缓存</b>TTL + 手动失效</div><div class="step"><b>5 日志</b>PV / 耗时 / 命中</div></div></div>
<div class="card"><h3>模板与页面解耦</h3><p>模板在「动态发布-模板管理」维护版本快照与在线预览; 页面在「页面管理」绑定模板、数据池脚本、缓存秒数、域名与参数定义, 发布后匿名访问 /p/{pageCode}。</p></div>
<#if contentList?size gt 0>
<#list contentList as c><div class="card"><h3>${c.title}</h3><p>${c.summary!''}</p></div></#list>
<#else>
<div class="card"><h3>数据池脚本可扩展</h3><p>在页面绑定阶段7 脚本引擎中的 dynPage 数据池脚本, 脚本 return JSON 即合并进模板模型; 未绑定脚本时内置 contentList 已发布内容列表可直接遍历。</p></div>
</#if>
</div></body></html>"""

ARTICLE_TPL = """<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>${env.pageName}</title>
<style>body{margin:0;font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;background:#f1f5f9;color:#1e293b}
.head{background:linear-gradient(135deg,#0f172a,#1d4ed8);color:#fff;padding:48px 24px;text-align:center}
.head h1{margin:0 0 8px;font-size:30px}.head p{margin:0;color:#bfdbfe}
.wrap{max-width:760px;margin:24px auto;padding:0 20px}.article{background:#fff;border-radius:16px;padding:32px;box-shadow:0 8px 30px rgba(15,23,42,.08);line-height:1.9}
.tag{display:inline-block;background:#dbeafe;color:#1d4ed8;border-radius:999px;padding:3px 12px;font-size:12px;margin-bottom:14px}</style></head><body>
<div class="head"><h1>${env.pageName}</h1><p>详情页模板 · 编码 ${env.pageCode} · 节点 ${env.nodeId}</p></div>
<div class="wrap"><div class="article"><span class="tag">FreeMarker 详情模板</span>
<p>这是一个绑定到 demo8_article 页面的详情骨架模板。实际项目中可在模板内通过数据池脚本查询内容正文、相关推荐与评论, 并复用模板版本回滚能力。</p>
<p>模板修改保存后自动生成版本快照, 可在「模板管理-版本」中一键回滚; 页面发布后前台匿名访问 /p/demo8_article。</p></div></div>
</body></html>"""


def cleanup():
    # 本地开发库连接走环境变量，避免把口令硬编码进公开仓库；
    # 本地演示默认口令见 deploy/.env.example（仅 127.0.0.1，生产必须更换）。
    conn = pymysql.connect(
        host=os.environ.get("CMPP_DB_HOST", "127.0.0.1"),
        port=int(os.environ.get("CMPP_DB_PORT", "3306")),
        user=os.environ.get("CMPP_DB_USER", "root"),
        password=os.environ.get("CMPP_DB_PASSWORD", "root"),
        database=os.environ.get("CMPP_DB_NAME", "cmpp_new"),
        charset="utf8mb4",
    )
    cur = conn.cursor()
    cur.execute("DELETE FROM page_access_log WHERE page_code LIKE 'demo8_%'")
    cur.execute("DELETE FROM page_def WHERE page_code LIKE 'demo8_%'")
    cur.execute("DELETE FROM template_version WHERE template_id IN (SELECT id FROM template_def WHERE template_code LIKE 'demo8_%')")
    cur.execute("DELETE FROM template_def WHERE template_code LIKE 'demo8_%'")
    conn.commit()
    conn.close()
    print("[seed] 已清理旧 demo8_ 数据")


def main():
    cleanup()
    login = api("POST", "/api/v1/auth/login", {"username": USER, "password": PWD, "captchaCode": "0000"})
    token = login["data"]["tokenValue"]
    print("[seed] 登录成功")

    t1 = api("POST", "/api/v1/templates", {
        "templateCode": "demo8_home", "templateName": "演示-首页科技风", "templateType": "page",
        "status": 1, "content": HOME_TPL, "remark": "阶段8 截图演示首页模板"
    }, token)["data"]
    t2 = api("POST", "/api/v1/templates", {
        "templateCode": "demo8_article", "templateName": "演示-详情页骨架", "templateType": "page",
        "status": 1, "content": ARTICLE_TPL, "remark": "阶段8 截图演示详情模板"
    }, token)["data"]
    print(f"[seed] 模板创建: home={t1} article={t2}")

    p1 = api("POST", "/api/v1/publish/pages", {
        "pageCode": "demo8_home", "pageName": "CMPP动态发布演示首页", "pageUrl": "/demo8/home.html",
        "templateId": t1, "cacheSeconds": 60, "status": 0, "nodeId": 19001,
        "paramsJson": "[]", "description": "阶段8 前台渲染演示"
    }, token)["data"]
    api("POST", f"/api/v1/publish/pages/{p1}/publish", None, token)

    p2 = api("POST", "/api/v1/publish/pages", {
        "pageCode": "demo8_article", "pageName": "CMPP详情页演示", "pageUrl": "/demo8/article.html",
        "templateId": t2, "cacheSeconds": 0, "status": 0, "nodeId": 19001,
        "paramsJson": "[]", "description": "阶段8 详情模板演示"
    }, token)["data"]
    api("POST", f"/api/v1/publish/pages/{p2}/publish", None, token)
    print(f"[seed] 页面创建并发布: home={p1} article={p2}")

    # 匿名访问产生 PV 与缓存命中
    for _ in range(3):
        anon_get("/p/demo8_home")
    anon_get("/p/demo8_article")
    print("[seed] 匿名访问完成: demo8_home x3, demo8_article x1")
    print("[seed] 前台地址: http://localhost:5173/p/demo8_home")


if __name__ == "__main__":
    main()
