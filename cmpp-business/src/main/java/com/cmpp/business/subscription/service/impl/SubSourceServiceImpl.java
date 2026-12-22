package com.cmpp.business.subscription.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.mapper.FormDefMapper;
import com.cmpp.business.subscription.entity.SubPushLog;
import com.cmpp.business.subscription.entity.SubSource;
import com.cmpp.business.subscription.entity.SubSubscription;
import com.cmpp.business.subscription.mapper.SubPushLogMapper;
import com.cmpp.business.subscription.mapper.SubSourceMapper;
import com.cmpp.business.subscription.mapper.SubSubscriptionMapper;
import com.cmpp.business.subscription.service.SubSourceService;
import com.cmpp.common.result.PageResult;
import com.cmpp.framework.datascope.DataScopeHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 数据源服务实现(阶段 9b-4)。
 * <p>对齐旧 SourceAction: 列表/新增(选表单)/修改/删除(级联订阅)/字段解析/旧库导入。
 * 旧库 cmpp_source 与 cmpp_source_subscribe 均为 0 行, 导入器仍保留只读导出+幂等导入链路。</p>
 *
 * @author licx 2026-12 全新重构
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubSourceServiceImpl implements SubSourceService {

    private final SubSourceMapper sourceMapper;
    private final SubSubscriptionMapper subscriptionMapper;
    private final SubPushLogMapper pushLogMapper;
    private final FormDefMapper formDefMapper;
    /** 跨模块只读 sys_node 做旧节点编码兜底映射; cmpp-business 不依赖 cmpp-system 实体 */
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    /** 阶段9b-6b-2 数据权限/节点隔离助手 */
    private final DataScopeHelper dataScopeHelper;

    @Override
    public PageResult<SubSource> page(long pageNum, long pageSize, String keyword, Long nodeId) {
        // 阶段9b-6b-2 节点访问授权收口(始终生效): 普通用户显式越权 nodeId 直接 10003
        dataScopeHelper.checkNodeAccessible(nodeId);
        LambdaQueryWrapper<SubSource> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            w.and(q -> q.like(SubSource::getName, keyword)
                    .or().like(SubSource::getDescription, keyword));
        }
        if (nodeId != null) {
            w.eq(SubSource::getNodeId, nodeId);
        }
        // 阶段9b-6b-2 行级数据范围(开关默认关): scope=2 本节点 / scope=3 本人
        dataScopeHelper.applyDataScope(w, nodeId, "node_id", "create_by");
        w.orderByDesc(SubSource::getId);
        Page<SubSource> page = sourceMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return PageResult.of(page);
    }

    @Override
    public List<SubSource> listByNode(Long nodeId) {
        LambdaQueryWrapper<SubSource> w = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            w.eq(SubSource::getNodeId, nodeId);
        }
        w.orderByDesc(SubSource::getId);
        return sourceMapper.selectList(w);
    }

    @Override
    public SubSource detail(Long id) {
        SubSource source = sourceMapper.selectById(id);
        if (source == null) {
            throw new IllegalArgumentException("数据源不存在: " + id);
        }
        return source;
    }

    @Override
    public SubSource create(SubSource body) {
        if (!StringUtils.hasText(body.getName())) {
            throw new IllegalArgumentException("数据源名称不能为空");
        }
        body.setId(null);
        if (!StringUtils.hasText(body.getSource())) {
            body.setSource("manual");
        }
        // 绑定表单但未显式给字段清单时, 后端按表单 Schema 自动解析(对齐旧 fieldList 动作)
        if (body.getFormId() != null && !StringUtils.hasText(body.getFieldList())) {
            body.setFieldList(toJson(formFields(body.getFormId())));
        }
        sourceMapper.insert(body);
        return body;
    }

    @Override
    public void update(Long id, SubSource body) {
        SubSource exists = detail(id);
        if (StringUtils.hasText(body.getName())) {
            exists.setName(body.getName());
        }
        if (body.getNodeId() != null) {
            exists.setNodeId(body.getNodeId());
        }
        if (body.getFormId() != null) {
            exists.setFormId(body.getFormId());
            // 换绑表单且未带字段清单时重新解析
            if (!StringUtils.hasText(body.getFieldList())) {
                exists.setFieldList(toJson(formFields(body.getFormId())));
            }
        }
        if (body.getFieldList() != null) {
            exists.setFieldList(body.getFieldList());
        }
        if (body.getDescription() != null) {
            exists.setDescription(body.getDescription());
        }
        sourceMapper.updateById(exists);
    }

    @Override
    public void delete(Long id) {
        detail(id);
        // 对齐旧 SourceAction.delete: 先删其下全部订阅, 再删数据源(均为逻辑删除)
        subscriptionMapper.delete(new LambdaQueryWrapper<SubSubscription>()
                .eq(SubSubscription::getSourceId, id));
        sourceMapper.deleteById(id);
    }

    @Override
    public List<Map<String, Object>> formFields(Long formId) {
        FormDef form = formDefMapper.selectById(formId);
        if (form == null) {
            throw new IllegalArgumentException("表单不存在: " + formId);
        }
        List<Map<String, Object>> fields = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(
                    form.getConfigJson() == null || form.getConfigJson().isBlank() ? "{}" : form.getConfigJson());
            // 新设计器结构: fields[].{field,label,type,maxLength,required}
            JsonNode arr = root.path("fields");
            // 兼容旧迁移表单结构: fieldsConfig.fieldsConfig[].{f_name,f_title,f_type,f_length}
            if (!arr.isArray()) {
                arr = root.path("fieldsConfig").path("fieldsConfig");
            }
            if (arr.isArray()) {
                Set<String> seen = new HashSet<>();
                for (JsonNode f : arr) {
                    String field = firstText(f, "field", "f_name");
                    if (!StringUtils.hasText(field) || !seen.add(field)) {
                        continue;
                    }
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("field", field);
                    m.put("title", firstText(f, "label", "f_title"));
                    m.put("type", firstText(f, "type", "f_type"));
                    m.put("length", firstText(f, "maxLength", "f_length"));
                    m.put("required", f.path("required").asBoolean(false));
                    fields.add(m);
                }
            }
        } catch (Exception e) {
            log.warn("解析表单字段失败 formId={}: {}", formId, e.getMessage());
            throw new IllegalArgumentException("表单配置解析失败: " + e.getMessage());
        }
        return fields;
    }

    @Override
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        long sourceTotal = sourceMapper.selectCount(null);
        long subTotal = subscriptionMapper.selectCount(null);
        long normalCount = subscriptionMapper.selectCount(
                new LambdaQueryWrapper<SubSubscription>().eq(SubSubscription::getStatus, 0));
        long abnormalCount = subscriptionMapper.selectCount(
                new LambdaQueryWrapper<SubSubscription>().in(SubSubscription::getStatus, 3, 4, 5));
        long stoppedCount = subscriptionMapper.selectCount(
                new LambdaQueryWrapper<SubSubscription>().eq(SubSubscription::getStatus, 2));
        LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();
        long todayPush = pushLogMapper.selectCount(
                new LambdaQueryWrapper<SubPushLog>().ge(SubPushLog::getCreateTime, todayStart));
        long successTotal = pushLogMapper.selectCount(
                new LambdaQueryWrapper<SubPushLog>().eq(SubPushLog::getStatus, "SUCCESS"));
        long failTotal = pushLogMapper.selectCount(
                new LambdaQueryWrapper<SubPushLog>().in(SubPushLog::getStatus, "FAIL", "SCRIPT_ERROR"));
        m.put("sourceTotal", sourceTotal);
        m.put("subTotal", subTotal);
        m.put("normalCount", normalCount);
        m.put("abnormalCount", abnormalCount);
        m.put("stoppedCount", stoppedCount);
        m.put("todayPush", todayPush);
        m.put("successTotal", successTotal);
        m.put("failTotal", failTotal);
        return m;
    }

    @Override
    public Map<String, Object> importSources(List<Map<String, Object>> sources) {
        int created = 0, updated = 0, formMapped = 0, nodeMapped = 0;
        Map<Long, Long> idMap = new HashMap<>();
        if (sources != null) {
            for (Map<String, Object> row : sources) {
                Long oldId = toLong(row.get("oldId") != null ? row.get("oldId") : row.get("id"));
                if (oldId == null) {
                    continue;
                }
                SubSource entity = sourceMapper.selectOne(new LambdaQueryWrapper<SubSource>()
                        .eq(SubSource::getOldId, oldId).last("LIMIT 1"));
                boolean isNew = entity == null;
                if (isNew) {
                    entity = new SubSource();
                    entity.setOldId(oldId);
                    entity.setSource("legacy");
                }
                entity.setName(str(row.get("name")));
                entity.setDescription(str(row.get("description") != null ? row.get("description") : row.get("des")));
                entity.setFieldList(str(row.get("fieldList") != null ? row.get("fieldList") : row.get("field_list")));
                // 旧节点 -> 新节点
                Integer oldNodeId = toInt(row.get("oldNodeId") != null ? row.get("oldNodeId") : row.get("nodeid"));
                entity.setOldNodeId(oldNodeId);
                Long newNodeId = mapNodeId(oldNodeId);
                if (newNodeId != null) {
                    entity.setNodeId(newNodeId);
                    nodeMapped++;
                }
                // 旧表单 -> 新表单(form_code 迁移时对齐旧 formId)
                Integer oldFormId = toInt(row.get("oldFormId") != null ? row.get("oldFormId") : row.get("formId"));
                entity.setOldFormId(oldFormId);
                Long newFormId = mapFormId(oldFormId);
                if (newFormId != null) {
                    entity.setFormId(newFormId);
                    formMapped++;
                }
                if (isNew) {
                    sourceMapper.insert(entity);
                    created++;
                } else {
                    sourceMapper.updateById(entity);
                    updated++;
                }
                idMap.put(oldId, entity.getId());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("updated", updated);
        result.put("formMapped", formMapped);
        result.put("nodeMapped", nodeMapped);
        result.put("idMap", idMap);
        return result;
    }

    /** 旧节点编码(node_code=旧 nodeid)映射到新 sys_node.id */
    private Long mapNodeId(Integer oldNodeId) {
        if (oldNodeId == null) {
            return null;
        }
        try {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT id FROM sys_node WHERE node_code = ? LIMIT 1", Long.class, String.valueOf(oldNodeId));
            return ids.isEmpty() ? null : ids.get(0);
        } catch (Exception e) {
            log.debug("节点映射失败 oldNodeId={}: {}", oldNodeId, e.getMessage());
            return null;
        }
    }

    /** 旧表单 ID 映射到新 form_def.id(form_code 对齐旧 formId) */
    private Long mapFormId(Integer oldFormId) {
        if (oldFormId == null) {
            return null;
        }
        FormDef form = formDefMapper.selectOne(new LambdaQueryWrapper<FormDef>()
                .eq(FormDef::getFormCode, String.valueOf(oldFormId)).last("LIMIT 1"));
        return form == null ? null : form.getId();
    }

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }

    private String firstText(JsonNode node, String primary, String fallback) {
        JsonNode v = node.get(primary);
        if (v != null && !v.asText().isBlank()) {
            return v.asText();
        }
        if (fallback != null) {
            v = node.get(fallback);
            if (v != null && !v.asText().isBlank()) {
                return v.asText();
            }
        }
        return null;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static Long toLong(Object o) {
        if (o == null || o.toString().isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer toInt(Object o) {
        Long l = toLong(o);
        return l == null ? null : l.intValue();
    }
}
