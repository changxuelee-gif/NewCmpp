#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
CMPP 旧自研工作流(JSON 图形) -> Flowable BPMN 2.0 + BPMNDI 迁移转换器
=====================================================================
开发者: licx 2026-12
里程碑: 阶段3 流程迁移转换器(旧 cmpp_wf_process_def.processDefInfo JSON -> 新系统 Flowable BPMN)

背景
----
旧 CMPP 工作流定义存于生产只读库表 cmpp_wf_process_def.processDefInfo(longtext),
是一套自研 JSON 图形(非 BPMN XML):

    {
      "graph": {"title","author","createTime","description"},
      "cells": {
        "ccCell#0": {
          "pos": {"x":1250,"y":760},          # 旧画布坐标(节点中心/左上, 本转换器按中心处理)
          "type": "begin|end|and|switch|async",
          "parent":   ["ccCell#2"],           # 入边来源(前驱), 可能多个(end/汇聚网关)
          "children": ["ccCell#19"],          # 出边目标(后继), switch 可多个分支
          "property": {
             "label": "节点名",
             "mailTo": "...", "mailToEnable": 1,
             "smsTo": "...",  "smsToEnable": 0,
             "remark": "...",
             "case": "flow18"                 # switch 分支键: 挂在【子节点】上, 是旧脚本 __condition__ 输出值
          }
        }
      }
    }

关键语义(经旧代码 SwitchConditionScriptPlugin 与 12 套真实 JSON 核对)
--------------------------------------------------------------------
1. parent/children 是双向冗余邻接表; 转换器只从 children 正向生成 sequenceFlow,
   再用 parent 反向补边兜底, 边集合去重。
2. switch 是排他网关: 旧引擎执行 switch 关联脚本(cmpp_wf_plugin_def, pluginType=条件脚本),
   脚本在 dataPool 写 __condition__ 字符串, 引擎用该值匹配某个 child.property.case 走分支。
   因此 case 是"分支键"而非布尔 UEL 表达式; 转换器生成可部署的占位条件
   ${__case_<键> == true}, 并在迁移报告中列出"需把旧脚本条件映射为新流程变量/网关条件"。
3. and 是旧活动节点(数量最多), 多数为后台推送/检测/更新(带 mailTo/smsTo 通知),
   本转换器默认映射为 userTask(保留人工办理入口, assignee=${assignee}, 与新系统演示一致);
   若该节点在 cmpp_wf_plugin_def 中绑定脚本/邮件/短信/子流程插件, 应在设计器改为
   serviceTask 并绑定实现(报告给出人工兜底清单)。
4. async 先映射为 userTask 并置 flowable:async="true"(迁移阶段不绑定 serviceTask 实现,
   避免 Flowable 部署校验缺实现; 运行时按需在设计器改 serviceTask 并绑定 JavaDelegate/脚本)。
5. 旧坐标 pos 直接复用为 BPMNDI 中心坐标(平移到非负), bpmn-js 设计器可直接回显;
   连线 waypoint 取形状边界交点, 避免直线穿过节点。

输出
----
output/bpmn/migrated_wf_<oldId>.bpmn20.xml   每套流程一个可部署 BPMN(含 BPMNDI)
output/migration-mapping.json                 旧 cell id -> 新 BPMN 元素 id / 边 / 条件 映射
output/迁移报告.md                             12 套(或 --only)转换统计与人工兜底清单

用法
----
python3 migrate_workflow.py                       # 转换输入目录下全部 wf_*.json
python3 migrate_workflow.py --only 2,5,6,8,9,12  # 只转 6 个在用流程(status=1)
python3 migrate_workflow.py --input-dir <目录> --output-dir <目录>

说明: 本脚本为零第三方依赖的 Python 参考实现(与冒烟脚本风格一致), 后续可移植为
cmpp-migration Maven 模块的 `migrate workflow` 子命令(Java)。
"""

import argparse
import collections
import datetime
import glob
import html
import json
import os
import re
import sys

# ---------------------------------------------------------------------------
# 常量: 旧节点类型 -> BPMN 元素类型 / 画布尺寸(宽,高)
# ---------------------------------------------------------------------------
TYPE_BPMN = {
    "begin": "startEvent",
    "end": "endEvent",
    "switch": "exclusiveGateway",
    "and": "userTask",
    # async 旧节点多为后台异步活动; Flowable 要求 serviceTask 必须有 class/expression/type 实现,
    # 而迁移阶段不绑定实现, 故统一映射为 userTask 并置 flowable:async=true(可部署、可回显, 运行时再改 serviceTask)。
    "async": "userTask",
}
# BPMNDI 形状尺寸(像素); start/end 圆形 36, 网关菱形 44, 任务矩形 100x80
SHAPE_SIZE = {
    "startEvent": (36, 36),
    "endEvent": (36, 36),
    "exclusiveGateway": (44, 44),
    "userTask": (100, 80),
    "serviceTask": (100, 80),
}
# 旧状态码 -> 中文(仅报告展示)
STATUS_TEXT = {1: "在用", 0: "其他/待确认", -1: "停用/旧版"}

# BPMN 2.0 命名空间(Flowable 7 + bpmn-js 可解析)
NS = (
    'xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" '
    'xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" '
    'xmlns:flowable="http://flowable.org/bpmn" '
    'xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" '
    'xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" '
    'xmlns:di="http://www.omg.org/spec/DD/20100524/DI"'
)


def esc(text):
    """XML 文本转义(名称/文档说明)。"""
    return html.escape(str(text if text is not None else ""), quote=True)


def sanitize_bpmn_id(raw, fallback):
    """把任意旧 id 清洗为合法 BPMN id(字母开头, 仅字母数字下划线)。"""
    s = re.sub(r"[^A-Za-z0-9_]", "_", str(raw))
    if not s or s[0].isdigit():
        s = "n_" + s
    return s


def clean_case_var(case):
    """旧分支键(如 programExits / flow18 / flow_category)清洗为合法流程变量名片段。"""
    s = re.sub(r"[^A-Za-z0-9_]", "_", str(case))
    if not s or s[0].isdigit():
        s = "c_" + s
    return s


def cell_num(cell_id):
    """从 ccCell#18 提取数字 18; 失败返回 None。"""
    m = re.search(r"(\d+)$", str(cell_id))
    return int(m.group(1)) if m else None


def boundary_point(cx, cy, w, h, bpmn_type, tx, ty):
    """
    计算从形状中心 (cx,cy) 指向目标中心 (tx,ty) 的射线与形状边界的交点。
    用于 BPMNEdge waypoint 起止点, 让连线落在形状边缘而非穿过中心。
    """
    dx, dy = tx - cx, ty - cy
    if dx == 0 and dy == 0:
        return cx, cy
    if bpmn_type in ("startEvent", "endEvent"):
        # 圆形: 半径 w/2
        r = w / 2.0
        dist = (dx * dx + dy * dy) ** 0.5 or 1.0
        return cx + dx * r / dist, cy + dy * r / dist
    if bpmn_type == "exclusiveGateway":
        # 菱形: |dx|/(w/2) + |dy|/(h/2) = 1
        ax = abs(dx) / (w / 2.0)
        ay = abs(dy) / (h / 2.0)
        s = 1.0 / (ax + ay) if (ax + ay) > 0 else 1.0
        return cx + dx * s, cy + dy * s
    # 矩形(userTask/serviceTask): 取先碰到的边
    if dx == 0:
        return cx, cy + (h / 2.0 if dy > 0 else -h / 2.0)
    if dy == 0:
        return cx + (w / 2.0 if dx > 0 else -w / 2.0), cy
    sx = (w / 2.0) / abs(dx)
    sy = (h / 2.0) / abs(dy)
    s = min(sx, sy)
    return cx + dx * s, cy + dy * s


def convert_one(wf, old_id, source_file):
    """
    转换单套旧流程 JSON。
    返回 dict: xml / mapping / stats / warnings。
    """
    graph = wf.get("graph", {}) or {}
    cells = wf.get("cells", {}) or {}
    warnings = []

    # 1) 节点映射: 旧 cellId -> BPMN 元素
    nodes = {}          # bpmnId -> dict(bpmnId, oldId, type, bpmnType, label, case, pos, prop)
    old_to_bpmn = {}    # 旧 cellId -> bpmnId
    for old_id_cell, cell in cells.items():
        old_type = (cell.get("type") or "").strip()
        bpmn_type = TYPE_BPMN.get(old_type)
        if not bpmn_type:
            warnings.append(f"节点 {old_id_cell} 未知类型 '{old_type}', 已按 userTask 兜底")
            bpmn_type = "userTask"
        num = cell_num(old_id_cell)
        bpmn_id = f"n{num}" if num is not None else sanitize_bpmn_id(old_id_cell, f"n{len(nodes)}")
        # 极端情况下 id 冲突(理论不会), 加后缀
        base_id = bpmn_id
        k = 1
        while bpmn_id in nodes:
            k += 1
            bpmn_id = f"{base_id}_{k}"
        prop = cell.get("property", {}) or {}
        nodes[bpmn_id] = {
            "bpmnId": bpmn_id,
            "oldId": old_id_cell,
            "oldType": old_type,
            "bpmnType": bpmn_type,
            "label": prop.get("label", "") or "",
            "case": prop.get("case", "") or "",
            "mailTo": prop.get("mailTo", "") or "",
            "smsTo": prop.get("smsTo", "") or "",
            "remark": prop.get("remark", "") or "",
            "mailToEnable": prop.get("mailToEnable", 0),
            "smsToEnable": prop.get("smsToEnable", 0),
            "pos": cell.get("pos", {}) or {},
        }
        old_to_bpmn[old_id_cell] = bpmn_id

    # 2) 坐标: 旧 pos 作为中心, 整体平移到非负; 缺失坐标按序号网格兜底
    xs = [n["pos"].get("x") for n in nodes.values() if isinstance(n["pos"].get("x"), (int, float))]
    ys = [n["pos"].get("y") for n in nodes.values() if isinstance(n["pos"].get("y"), (int, float))]
    off_x = (30 - min(xs)) if xs else 30
    off_y = (30 - min(ys)) if ys else 30
    auto_idx = 0
    for n in nodes.values():
        px, py = n["pos"].get("x"), n["pos"].get("y")
        if isinstance(px, (int, float)) and isinstance(py, (int, float)):
            n["cx"], n["cy"] = px + off_x, py + off_y
        else:
            # 无坐标: 简单纵向网格兜底
            n["cx"], n["cy"] = 120 + (auto_idx % 3) * 180, 80 + auto_idx * 120
            auto_idx += 1
        w, h = SHAPE_SIZE[n["bpmnType"]]
        n["w"], n["h"] = w, h

    # 3) 边: 从 children 正向生成, parent 反向补边, 集合去重
    edge_set = set()
    edges = []  # dict(flowId, src, dst, oldSrc, oldDst, condition, oldCase)

    def add_edge(src_old, dst_old):
        if src_old not in old_to_bpmn or dst_old not in old_to_bpmn:
            warnings.append(f"边引用缺失节点: {src_old} -> {dst_old}(已跳过)")
            return
        s, t = old_to_bpmn[src_old], old_to_bpmn[dst_old]
        key = (s, t)
        if key in edge_set:
            return
        edge_set.add(key)
        # 条件: 仅当 source 是 switch(排他网关) 时, 取 target 子节点 property.case
        cond = None
        old_case = None
        if nodes[s]["bpmnType"] == "exclusiveGateway":
            old_case = nodes[t]["case"]
            if old_case:
                cond = "${__case_%s == true}" % clean_case_var(old_case)
        flow_id = f"f_{s}_{t}"
        base = flow_id
        k = 1
        while any(e["flowId"] == flow_id for e in edges):
            k += 1
            flow_id = f"{base}_{k}"
        edges.append({
            "flowId": flow_id, "src": s, "dst": t,
            "oldSrc": src_old, "oldDst": dst_old,
            "condition": cond, "oldCase": old_case,
        })

    for old_id_cell, cell in cells.items():
        for child in (cell.get("children", []) or []):
            add_edge(old_id_cell, child)
    for old_id_cell, cell in cells.items():
        for parent in (cell.get("parent", []) or []):
            add_edge(parent, old_id_cell)

    # 4) 网关规范化(Flowable 校验):
    #    a) 排他网关只有 1 条出边时不允许带条件 -> 降级为普通 gateway(不参与条件路由, 仅作汇聚/透传)
    #    b) 多出口网关: 第一条无 case 的边设为 default; 全部带 case 时告警(运行时需覆盖全部出口)
    gateway_default = {}
    for n in nodes.values():
        if n["bpmnType"] != "exclusiveGateway":
            continue
        out = [e for e in edges if e["src"] == n["bpmnId"]]
        if len(out) <= 1:
            # 单出口: 去掉该边上的占位条件, 网关降级为普通网关(Flowable 中用 exclusiveGateway 但不设条件也可,
            # 这里保留 exclusiveGateway 形状, 仅清除条件以通过校验; 语义等价于透传)
            for e in out:
                if e["condition"]:
                    e["condition"] = None
                    e["singleOutCleared"] = True
            if len(out) == 1 and out[0]["oldCase"]:
                warnings.append(
                    f"网关 {n['bpmnId']}({n['label']}) 仅 1 条出边, 已清除分支条件(旧 case={out[0]['oldCase']}); "
                    f"若该节点确为条件分支, 需在设计器补全出口与条件")
            continue
        no_case = [e for e in out if not e["oldCase"]]
        if no_case:
            gateway_default[n["bpmnId"]] = no_case[0]["flowId"]
        else:
            warnings.append(
                f"网关 {n['bpmnId']}({n['label']}) 所有出边均带分支键, 未设置默认流; "
                f"运行时需保证条件覆盖全部出口, 否则 Flowable 会抛无默认流向异常")

    # 5) 组装 BPMN XML
    proc_key = f"migrated_wf_{old_id}"
    proc_name = graph.get("title") or f"旧流程{old_id}"
    now = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    lines = []
    lines.append('<?xml version="1.0" encoding="UTF-8"?>')
    lines.append(f'<!-- CMPP 旧工作流迁移产物: 旧 id={old_id} 来源={os.path.basename(source_file)} '
                 f'转换时间={now} 开发者=licx 2026-12 -->')
    lines.append(f'<definitions {NS} targetNamespace="http://cmpp.com/migration">')
    lines.append(f'  <process id="{proc_key}" name="{esc(proc_name)}" isExecutable="true">')
    # 流程级 documentation(迁移溯源)
    desc = graph.get("description", "") or ""
    lines.append(f'    <documentation>旧流程ID={old_id}; 旧节点数={len(cells)}; '
                 f'旧作者={esc(graph.get("author",""))}; 旧创建时间={esc(graph.get("createTime",""))}; '
                 f'旧说明={esc(desc)}; 由 migrate_workflow.py 自动转换, 分支条件为占位 UEL, 需人工映射。</documentation>')

    # 5.1 节点
    for n in nodes.values():
        bid, btype, label = n["bpmnId"], n["bpmnType"], n["label"]
        if btype == "startEvent":
            lines.append(f'    <startEvent id="{bid}" name="{esc(label)}"/>')
        elif btype == "endEvent":
            lines.append(f'    <endEvent id="{bid}" name="{esc(label)}"/>')
        elif btype == "exclusiveGateway":
            default_attr = f' default="{gateway_default[bid]}"' if bid in gateway_default else ""
            lines.append(f'    <exclusiveGateway id="{bid}" name="{esc(label)}"{default_attr}/>')
        elif btype == "userTask":
            # and 默认人工任务; async 旧节点同样先落 userTask 并标记异步(避免 serviceTask 缺实现导致部署校验失败)
            async_attr = ' flowable:async="true"' if n["oldType"] == "async" else ""
            lines.append(f'    <userTask id="{bid}" name="{esc(label)}" flowable:assignee="${{assignee}}"{async_attr}>')
            lines.append(f'      <documentation>旧类型={esc(n["oldType"])}; 旧ID={esc(n["oldId"])}; '
                         f'通知 mailTo={esc(n["mailTo"])} smsTo={esc(n["smsTo"])}; '
                         f'备注={esc(n["remark"])}; 默认映射为人工任务, 若为自动推送/脚本节点请在设计器改 serviceTask 并绑定实现。</documentation>')
            lines.append('    </userTask>')
        elif btype == "serviceTask":
            lines.append(f'    <serviceTask id="{bid}" name="{esc(label)}" flowable:async="true">')
            lines.append(f'      <documentation>旧类型=async; 旧ID={esc(n["oldId"])}; '
                         f'需绑定 JavaDelegate/脚本实现; 通知 mailTo={esc(n["mailTo"])} smsTo={esc(n["smsTo"])}。</documentation>')
            lines.append('    </serviceTask>')

    # 5.2 连线
    for e in edges:
        if e["condition"]:
            lines.append(f'    <sequenceFlow id="{e["flowId"]}" sourceRef="{e["src"]}" targetRef="{e["dst"]}">')
            lines.append(f'      <documentation>旧分支键={esc(e["oldCase"])}; 旧标签见目标节点; 占位条件需人工映射为真实变量/脚本输出。</documentation>')
            lines.append(f'      <conditionExpression xsi:type="tFormalExpression">{esc(e["condition"])}</conditionExpression>')
            lines.append('    </sequenceFlow>')
        else:
            lines.append(f'    <sequenceFlow id="{e["flowId"]}" sourceRef="{e["src"]}" targetRef="{e["dst"]}"/>')

    lines.append('  </process>')

    # 5.3 BPMNDI 图形交换信息(复用旧坐标)
    lines.append(f'  <bpmndi:BPMNDiagram id="BPMNDiagram_{proc_key}">')
    lines.append(f'    <bpmndi:BPMNPlane id="BPMNPlane_{proc_key}" bpmnElement="{proc_key}">')
    for n in nodes.values():
        w, h = n["w"], n["h"]
        x, y = n["cx"] - w / 2.0, n["cy"] - h / 2.0
        lines.append(f'      <bpmndi:BPMNShape id="shape_{n["bpmnId"]}" bpmnElement="{n["bpmnId"]}">')
        lines.append(f'        <dc:Bounds x="{x:.1f}" y="{y:.1f}" width="{w}" height="{h}"/>')
        lines.append('      </bpmndi:BPMNShape>')
    for e in edges:
        s, t = nodes[e["src"]], nodes[e["dst"]]
        x1, y1 = boundary_point(s["cx"], s["cy"], s["w"], s["h"], s["bpmnType"], t["cx"], t["cy"])
        x2, y2 = boundary_point(t["cx"], t["cy"], t["w"], t["h"], t["bpmnType"], s["cx"], s["cy"])
        lines.append(f'      <bpmndi:BPMNEdge id="edge_{e["flowId"]}" bpmnElement="{e["flowId"]}">')
        lines.append(f'        <di:waypoint x="{x1:.1f}" y="{y1:.1f}"/>')
        lines.append(f'        <di:waypoint x="{x2:.1f}" y="{y2:.1f}"/>')
        lines.append('      </bpmndi:BPMNEdge>')
    lines.append('    </bpmndi:BPMNPlane>')
    lines.append('  </bpmndi:BPMNDiagram>')
    lines.append('</definitions>')
    xml = "\n".join(lines) + "\n"

    # 6) 统计与映射
    type_counter = collections.Counter(n["bpmnType"] for n in nodes.values())
    old_type_counter = collections.Counter(n["oldType"] for n in nodes.values())
    cond_count = sum(1 for e in edges if e["condition"])
    notify_count = sum(1 for n in nodes.values() if n["mailTo"] or n["smsTo"])
    stats = {
        "oldId": old_id,
        "oldProcessName": proc_name,
        "oldNodeId": graph.get("nodeId", ""),
        "oldStatus": graph.get("status", ""),
        "newProcessKey": proc_key,
        "nodeCount": len(nodes),
        "edgeCount": len(edges),
        "typeDistribution": dict(type_counter),
        "oldTypeDistribution": dict(old_type_counter),
        "conditionalEdges": cond_count,
        "notifyNodes": notify_count,
        "gatewayDefault": gateway_default,
        "warnings": warnings,
    }
    mapping = {
        "oldProcessId": old_id,
        "oldProcessName": proc_name,
        "newProcessKey": proc_key,
        "cells": {
            n["oldId"]: {
                "bpmnId": n["bpmnId"], "oldType": n["oldType"], "bpmnType": n["bpmnType"],
                "label": n["label"], "oldCase": n["case"],
                "pos": {"x": n["cx"], "y": n["cy"]},
            } for n in nodes.values()
        },
        "edges": [
            {"flowId": e["flowId"], "source": e["src"], "target": e["dst"],
             "oldSource": e["oldSrc"], "oldTarget": e["oldDst"],
             "condition": e["condition"], "oldCase": e["oldCase"]}
            for e in edges
        ],
    }
    return {"xml": xml, "mapping": mapping, "stats": stats}


def write_report(all_stats, out_path):
    """生成 Markdown 迁移报告。"""
    now = datetime.datetime.now().strftime("%Y-%m-%d %H:%M")
    L = []
    L.append("# 旧 CMPP 工作流(JSON 图形) -> Flowable BPMN 迁移报告")
    L.append("")
    L.append(f"- 生成时间: {now}（开发者 licx 2026-12，由 `migrate_workflow.py` 自动生成）")
    L.append("- 来源: 生产只读库 `cmpp_wf_process_def.processDefInfo` 导出的 12 套 JSON（`数据库盘点/工作流原始JSON/wf_*.json`）")
    L.append("- 目标: 新系统 Flowable 7 可部署 BPMN 2.0（含 BPMNDI 坐标，bpmn-js 设计器可回显）")
    L.append("- 转换范围: 结构全量覆盖 begin/end/and/switch/async；**分支条件为可部署占位 UEL，需人工映射旧脚本条件**；插件/邮件/短信/子流程为人工兜底项。")
    L.append("")
    L.append("## 一、转换总览")
    L.append("")
    L.append("| 旧ID | 旧流程名 | 状态 | 新 processKey | 节点 | 连线 | 条件边 | 通知节点 | 类型分布 |")
    L.append("|---:|---|---|---|---:|---:|---:|---:|---|")
    for s in all_stats:
        st = STATUS_TEXT.get(s["oldStatus"], s["oldStatus"])
        # 报告展示旧节点类型分布(更贴近旧系统); BPMN 映射后 and/async 均落 userTask
        dist = ", ".join(f"{k}={v}" for k, v in sorted(s.get("oldTypeDistribution", s["typeDistribution"]).items()))
        L.append(f"| {s['oldId']} | {s['oldProcessName']} | {st} | `{s['newProcessKey']}` | "
                 f"{s['nodeCount']} | {s['edgeCount']} | {s['conditionalEdges']} | {s['notifyNodes']} | {dist} |")
    L.append("")
    L.append("## 二、映射规则")
    L.append("")
    L.append("| 旧元素 | 新 BPMN 元素 | 说明 |")
    L.append("|---|---|---|")
    L.append("| `begin` | `startEvent` | 流程起点 |")
    L.append("| `end` | `endEvent` | 流程终点（支持多入边汇聚） |")
    L.append("| `switch` | `exclusiveGateway` | 排他网关；多入边时兼具汇聚语义，运行时语义需按旧引擎核对 |")
    L.append("| `and` | `userTask` | 默认人工任务，`flowable:assignee=${assignee}`；自动推送/脚本节点应改 `serviceTask` |")
    L.append("| `async` | `userTask` + `flowable:async=true` | 迁移阶段不绑定 serviceTask 实现（Flowable 强制要求 class/expression/type），先落异步用户任务保证可部署；运行时按需改 `serviceTask` |")
    L.append("| 单出口 `switch` | `exclusiveGateway`（清除条件） | 排他网关仅 1 条出边时 Flowable 禁止带条件，转换器清除占位条件并告警，需人工补全分支 |")
    L.append("| `parent/children` | `sequenceFlow` | 邻接表正向生成 + 反向补边去重 |")
    L.append("| `property.case` | 占位条件 `${__case_<键> == true}` | 旧值是脚本 `__condition__` 输出的分支键，非布尔表达式，**必须人工映射** |")
    L.append("| `pos.x/y` | `BPMNDiagram/BPMNShape/Bounds` | 复用旧画布坐标（平移到非负），连线取形状边界交点 |")
    L.append("| `mailTo/smsTo/remark` | `documentation` | 保留溯源信息；通知接入新系统统一消息中心（企业微信/邮件/短信） |")
    L.append("")
    L.append("## 三、人工兜底清单（转换器不自动完成）")
    L.append("")
    L.append("1. **分支条件映射（最高优先级）**：旧 `switch` 由 `cmpp_wf_plugin_def` 中条件脚本（`SwitchConditionScriptPlugin`）执行，")
    L.append("   脚本写 `dataPool.__condition__` 返回分支键（如 `programExits`、`flow18`、`flow_category`）。转换产物用 `${__case_<键> == true}` 占位，")
    L.append("   上线前需把旧脚本判定逻辑改写为新流程变量/网关条件（或用 Groovy/JS 脚本任务产出同名变量），并在设计器中逐条核对。")
    L.append("2. **and 节点性质判定**：默认 `userTask`；若节点实际是后台推送/抓取/数据更新（旧插件表 `cmpp_wf_plugin_def` 按 activityid 关联，共 155 条插件），")
    L.append("   应在设计器改为 `serviceTask` 并绑定 JavaDelegate/脚本；邮件/RTX/短信通知改为任务监听器或消息服务。")
    L.append("3. **插件迁移**：`pluginType` 对应邮件/RTX/短信/脚本/子流程/条件执行/异常停止（`mailTo/rtxTo/smsTo/scriptType/stopOnException/subRoutine/executeCase/cfgCode`），")
    L.append("   RTX 替换为企业微信/钉钉；子流程（subRoutine）映射为 BPMN callActivity；异常停止映射为边界事件/错误结束。")
    L.append("4. **在途实例**：`cmpp_wf_process_context` 中的运行中实例优先在旧系统办结；无法办结的导出只读归档，新系统按新定义重建实例。")
    L.append("5. **多入边 switch/end 的汇聚语义**：旧引擎对汇聚网关/结束节点的等待与合并语义需在测试环境用历史实例回放验证。")
    L.append("6. **停用流程**：status=-1（id=1/3/4/11）与 status=0（id=7/10）默认也已生成 XML 供归档参考；生产迁移优先 6 个 status=1 在用流程（id=2/5/6/8/9/12）。")
    L.append("")
    L.append("## 四、各流程转换告警")
    L.append("")
    any_warn = False
    for s in all_stats:
        if s["warnings"]:
            any_warn = True
            L.append(f"### 旧流程 {s['oldId']} {s['oldProcessName']}")
            for w in s["warnings"]:
                L.append(f"- {w}")
            L.append("")
    if not any_warn:
        L.append("无结构性告警（所有节点/边引用完整）。")
        L.append("")
    L.append("## 五、复现")
    L.append("")
    L.append("```bash")
    L.append("cd cmpp-new/migration/workflow")
    L.append("python3 migrate_workflow.py --input-dir ../../../数据库盘点/工作流原始JSON --output-dir ./output")
    L.append("# 仅转换 6 个在用流程: --only 2,5,6,8,9,12")
    L.append("```")
    L.append("")
    with open(out_path, "w", encoding="utf-8") as f:
        f.write("\n".join(L))


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    # 默认优先使用工程内自包含 input/ 目录(随交付 zip 分发); 不存在时回退到主项目盘点导出目录
    bundled_in = os.path.join(here, "input")
    legacy_in = os.path.normpath(os.path.join(here, "..", "..", "..", "数据库盘点", "工作流原始JSON"))
    default_in = bundled_in if os.path.isdir(bundled_in) else legacy_in
    default_out = os.path.join(here, "output")
    ap = argparse.ArgumentParser(description="旧 CMPP JSON 工作流 -> BPMN+DI 迁移转换器")
    ap.add_argument("--input-dir", default=default_in, help="wf_*.json 所在目录")
    ap.add_argument("--output-dir", default=default_out, help="输出目录")
    ap.add_argument("--only", default="", help="仅转换指定旧流程 id, 逗号分隔, 如 2,5,6")
    args = ap.parse_args()

    if not os.path.isdir(args.input_dir):
        print(f"[ERROR] 输入目录不存在: {args.input_dir}", file=sys.stderr)
        sys.exit(2)
    os.makedirs(os.path.join(args.output_dir, "bpmn"), exist_ok=True)

    only = {x.strip() for x in args.only.split(",") if x.strip()}
    files = sorted(glob.glob(os.path.join(args.input_dir, "wf_*.json")),
                   key=lambda p: int(re.search(r"wf_(\d+)\.json", p).group(1)))
    if only:
        files = [f for f in files if re.search(r"wf_(\d+)\.json", f).group(1) in only]

    all_stats = []
    all_mapping = {}
    for fp in files:
        old_id = re.search(r"wf_(\d+)\.json", fp).group(1)
        with open(fp, "r", encoding="utf-8") as f:
            wf = json.load(f)
        # 状态从文件名无法获得, 从 wf_def 清单不可得时留空; 报告状态以盘点 CSV 为准(此处仅占位)
        wf.setdefault("graph", {}).setdefault("status", "")
        result = convert_one(wf, old_id, fp)
        out_xml = os.path.join(args.output_dir, "bpmn", f"migrated_wf_{old_id}.bpmn20.xml")
        with open(out_xml, "w", encoding="utf-8") as f:
            f.write(result["xml"])
        all_stats.append(result["stats"])
        all_mapping[old_id] = result["mapping"]
        print(f"[OK] wf_{old_id}: {result['stats']['nodeCount']} 节点 / {result['stats']['edgeCount']} 连线 "
              f"/ {result['stats']['conditionalEdges']} 条件边 -> {os.path.basename(out_xml)}")
        for w in result["stats"]["warnings"]:
            print(f"     [WARN] {w}")

    with open(os.path.join(args.output_dir, "migration-mapping.json"), "w", encoding="utf-8") as f:
        json.dump(all_mapping, f, ensure_ascii=False, indent=2)
    write_report(all_stats, os.path.join(args.output_dir, "迁移报告.md"))
    print(f"\n共转换 {len(all_stats)} 套流程; 映射与报告已写入: {args.output_dir}")


if __name__ == "__main__":
    main()
