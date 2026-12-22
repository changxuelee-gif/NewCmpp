package com.cmpp.business.script.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.script.engine.ScriptPluginRegistry;
import com.cmpp.business.script.entity.PluginDef;
import com.cmpp.business.script.mapper.PluginDefMapper;
import com.cmpp.business.script.service.PluginService;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 插件中心服务实现(阶段7)。
 *
 * @author licx
 */
@Service
public class PluginServiceImpl implements PluginService {

    private final PluginDefMapper pluginDefMapper;
    private final ScriptPluginRegistry registry;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PluginServiceImpl(PluginDefMapper pluginDefMapper, ScriptPluginRegistry registry) {
        this.pluginDefMapper = pluginDefMapper;
        this.registry = registry;
    }

    @Override
    public List<Map<String, Object>> builtinDocs() {
        return registry.listDocs();
    }

    @Override
    public PageResult<PluginDef> legacyPage(long pageNum, long pageSize, Integer pluginType, Integer nodeId, String keyword) {
        LambdaQueryWrapper<PluginDef> w = new LambdaQueryWrapper<>();
        w.eq(PluginDef::getBuiltin, 0);
        if (pluginType != null) {
            w.eq(PluginDef::getPluginType, pluginType);
        }
        if (nodeId != null) {
            w.eq(PluginDef::getNodeId, nodeId);
        }
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(PluginDef::getPluginName, keyword)
                    .or().like(PluginDef::getMailTo, keyword)
                    .or().like(PluginDef::getCfgCode, keyword)
                    .or().like(PluginDef::getScriptType, keyword));
        }
        w.orderByAsc(PluginDef::getLegacyId);
        Page<PluginDef> page = pluginDefMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return PageResult.of(page);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLegacyPlugins(List<Map<String, Object>> items) {
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> row : items) {
                try {
                    Integer legacyId = toInt(row.get("id"));
                    if (legacyId == null) {
                        failed++;
                        errors.add("缺少 id: " + row);
                        continue;
                    }
                    String rawJson = objectMapper.writeValueAsString(row);
                    // 含逻辑删除行查询: 唯一索引 uk_scr_plugin_legacy 不区分 deleted, 重导需恢复
                    PluginDef existing = pluginDefMapper.selectByLegacyIdIncludeDeleted(legacyId);
                    if (existing == null) {
                        PluginDef p = new PluginDef();
                        p.setPluginCode("wfplugin_" + legacyId);
                        p.setPluginName(str(row.get("pluginName")));
                        p.setCategory("旧工作流插件");
                        p.setDescription("旧 cmpp_wf_plugin_def 归档(pluginType=" + str(row.get("pluginType")) + ")");
                        p.setBuiltin(0);
                        p.setEnabled(1);
                        p.setLegacyId(legacyId);
                        p.setPluginType(toInt(row.get("pluginType")));
                        p.setNodeId(toInt(row.get("nodeId")));
                        p.setActivityId(toInt(row.get("activityid")));
                        p.setMailTo(str(row.get("mailTo")));
                        p.setRtxTo(str(row.get("rtxTo")));
                        p.setSmsTo(str(row.get("smsTo")));
                        p.setScriptType(str(row.get("scriptType")));
                        p.setStopOnException(str(row.get("stopOnException")));
                        p.setExecuteCase(str(row.get("executeCase")));
                        p.setCfgCode(str(row.get("cfgCode")));
                        p.setRawJson(rawJson);
                        p.setImportTime(LocalDateTime.now());
                        p.setCreateTime(LocalDateTime.now());
                        pluginDefMapper.insert(p);
                        created++;
                    } else {
                        if (existing.getDeleted() != null && existing.getDeleted() == 1) {
                            pluginDefMapper.restoreById(existing.getId());
                            existing.setDeleted(0);
                        }
                        existing.setPluginName(str(row.get("pluginName")));
                        existing.setPluginType(toInt(row.get("pluginType")));
                        existing.setNodeId(toInt(row.get("nodeId")));
                        existing.setActivityId(toInt(row.get("activityid")));
                        existing.setMailTo(str(row.get("mailTo")));
                        existing.setRtxTo(str(row.get("rtxTo")));
                        existing.setSmsTo(str(row.get("smsTo")));
                        existing.setScriptType(str(row.get("scriptType")));
                        existing.setStopOnException(str(row.get("stopOnException")));
                        existing.setExecuteCase(str(row.get("executeCase")));
                        existing.setCfgCode(str(row.get("cfgCode")));
                        existing.setRawJson(rawJson);
                        existing.setImportTime(LocalDateTime.now());
                        existing.setUpdateTime(LocalDateTime.now());
                        pluginDefMapper.updateById(existing);
                        updated++;
                    }
                } catch (Exception e) {
                    failed++;
                    errors.add(e.getMessage());
                }
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("total", items == null ? 0 : items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        return result;
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private Integer toInt(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
