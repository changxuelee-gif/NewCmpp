package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysNode;
import com.cmpp.system.mapper.SysNodeMapper;
import com.cmpp.system.service.NodeInitService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 频道/节点管理(对应旧 cmpp_node 11 个节点: 19001 凤凰FM主生产 等)
 * <p>
 * 阶段9b-1 增强: 承接旧 cmpp_node 的 remote/masterdb/slavedb/publicsearch/privatesearch/nosql/env
 * 七段环境 JSON, 并提供旧库幂等导入。旧 cmpp_node.id 为业务节点编码(被 interface/message/resource.nodeid 引用)。
 * 阶段9b-6: 新增/导入节点后调用 NodeInitService 初始化运行时门户配置(对齐旧 SysInitializationService.init)。
 * 开发者: licx 2026-12 全新重构
 * 权限标识: system:node:list/add/edit/remove
 */
@Tag(name = "系统管理-频道节点")
@RestController
@RequestMapping("/api/v1/system/nodes")
@RequiredArgsConstructor
public class SysNodeController {

    private final SysNodeMapper nodeMapper;
    private final ObjectMapper objectMapper;
    private final NodeInitService nodeInitService;

    @Operation(summary = "分页查询节点")
    @GetMapping("/page")
    @SaCheckPermission("system:node:list")
    public Result<PageResult<SysNode>> page(@RequestParam(defaultValue = "1") long pageNum,
                                           @RequestParam(defaultValue = "10") long pageSize,
                                           @RequestParam(required = false) String keyword) {
        Page<SysNode> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysNode> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(SysNode::getNodeName, keyword).or().like(SysNode::getNodeCode, keyword)
                    .or().like(SysNode::getOldId, keyword));
        }
        qw.orderByAsc(SysNode::getId);
        nodeMapper.selectPage(page, qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "全部启用节点(下拉用)")
    @GetMapping("/list")
    @SaCheckPermission("system:node:list")
    public Result<List<SysNode>> list() {
        return Result.ok(nodeMapper.selectList(new LambdaQueryWrapper<SysNode>()
                .eq(SysNode::getStatus, 0).orderByAsc(SysNode::getId)));
    }

    @Operation(summary = "节点详情")
    @GetMapping("/{id}")
    @SaCheckPermission("system:node:list")
    public Result<SysNode> detail(@PathVariable Long id) {
        return Result.ok(nodeMapper.selectById(id));
    }

    @Operation(summary = "新增节点")
    @PostMapping
    @SaCheckPermission("system:node:add")
    @OperLog(title = "频道节点", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody SysNode node) {
        validateEnvJson(node);
        nodeMapper.insert(node);
        // 阶段9b-6 对齐旧 NodeAction.add -> SysInitializationService.init: 新建节点初始化运行时门户默认配置
        nodeInitService.initNode(node.getId(), node.getNodeCode());
        return Result.ok();
    }

    @Operation(summary = "更新节点")
    @PutMapping
    @SaCheckPermission("system:node:edit")
    @OperLog(title = "频道节点", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody SysNode node) {
        validateEnvJson(node);
        nodeMapper.updateById(node);
        return Result.ok();
    }

    @Operation(summary = "删除节点")
    @DeleteMapping("/{id}")
    @SaCheckPermission("system:node:remove")
    @OperLog(title = "频道节点", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        nodeMapper.deleteById(id);
        return Result.ok();
    }

    @Operation(summary = "旧 cmpp_node 幂等导入(按 oldId, 其次 nodeCode 匹配)")
    @PostMapping("/import")
    @SaCheckPermission("system:node:add")
    @OperLog(title = "频道节点-旧库导入", businessType = OperLogType.INSERT)
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        Object raw = body == null ? null : body.get("items");
        List<SysNode> items = objectMapper.convertValue(raw, new TypeReference<List<SysNode>>() {
        });
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (items != null) {
            for (int i = 0; i < items.size(); i++) {
                SysNode it = items.get(i);
                try {
                    validateEnvJson(it);
                    // 匹配优先级: old_id(旧主键) -> node_code(旧业务编码)
                    SysNode exist = null;
                    if (it.getOldId() != null) {
                        exist = nodeMapper.selectOne(new LambdaQueryWrapper<SysNode>()
                                .eq(SysNode::getOldId, it.getOldId()).last("limit 1"));
                    }
                    if (exist == null && it.getNodeCode() != null && !it.getNodeCode().isBlank()) {
                        exist = nodeMapper.selectOne(new LambdaQueryWrapper<SysNode>()
                                .eq(SysNode::getNodeCode, it.getNodeCode()).last("limit 1"));
                    }
                    if (exist == null) {
                        it.setId(null);
                        if (it.getStatus() == null) {
                            it.setStatus(0);
                        }
                        nodeMapper.insert(it);
                        created++;
                        // 阶段9b-6 旧库导入新建节点同样初始化默认门户配置(幂等, 内部异常不阻断导入)
                        nodeInitService.initNode(it.getId(), it.getNodeCode());
                    } else {
                        it.setId(exist.getId());
                        // updateById 默认忽略 null 字段, 新库 domain/env/status/remark 为空时保留原值
                        nodeMapper.updateById(it);
                        updated++;
                    }
                } catch (Exception e) {
                    failed++;
                    errors.add("第" + (i + 1) + "条: " + e.getMessage());
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", items == null ? 0 : items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        return Result.ok(result);
    }

    /** 校验七段环境 JSON 非空时必须是合法 JSON(对象/数组) */
    private void validateEnvJson(SysNode n) {
        String[] jsons = {
                n.getRemoteJson(), n.getMasterDbJson(), n.getSlaveDbJson(),
                n.getPublicSearchJson(), n.getPrivateSearchJson(), n.getNosqlJson(), n.getEnvJson()
        };
        for (String json : jsons) {
            if (json != null && !json.isBlank()) {
                try {
                    objectMapper.readTree(json);
                } catch (Exception e) {
                    throw new IllegalArgumentException("节点环境 JSON 格式非法: " + e.getMessage());
                }
            }
        }
    }
}
