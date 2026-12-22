package com.cmpp.business.openapi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.openapi.entity.OpenApiCallLog;
import com.cmpp.business.openapi.entity.OpenInterface;
import com.cmpp.business.openapi.mapper.OpenApiCallLogMapper;
import com.cmpp.business.openapi.mapper.OpenInterfaceMapper;
import com.cmpp.business.openapi.service.OpenInterfaceService;
import com.cmpp.common.result.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 开放接口定义服务实现(阶段 9b-3)。
 * <p>开发者: licx 2026-12。旧 cmpp_interface 元数据全量平移; 脚本/模板正文在新系统内直接入库。</p>
 *
 * @author licx
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenInterfaceServiceImpl implements OpenInterfaceService {

    private final OpenInterfaceMapper interfaceMapper;
    private final OpenApiCallLogMapper callLogMapper;
    /** 跨模块只读 sys_node 做旧节点编码兜底映射; cmpp-business 不依赖 cmpp-system, 用 JdbcTemplate 解耦 */
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public PageResult<OpenInterface> page(long pageNum, long pageSize, String keyword, Long nodeId,
                                          Integer reqLogin, Integer status) {
        LambdaQueryWrapper<OpenInterface> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            w.and(q -> q.like(OpenInterface::getName, keyword)
                    .or().like(OpenInterface::getDescription, keyword)
                    .or().like(OpenInterface::getCreator, keyword));
        }
        if (nodeId != null) {
            w.eq(OpenInterface::getNodeId, nodeId);
        }
        if (reqLogin != null) {
            w.eq(OpenInterface::getReqLogin, reqLogin);
        }
        if (status != null) {
            w.eq(OpenInterface::getStatus, status);
        }
        w.orderByDesc(OpenInterface::getId);
        Page<OpenInterface> page = interfaceMapper.selectPage(new Page<>(pageNum, pageSize), w);

        // 批量填充累计调用次数(避免 N+1)
        List<OpenInterface> records = page.getRecords();
        if (records != null && !records.isEmpty()) {
            List<Long> ids = records.stream().map(OpenInterface::getId).toList();
            List<Map<String, Object>> cntRows = callLogMapper.selectMaps(
                    new QueryWrapper<OpenApiCallLog>()
                            .select("interface_id", "count(*) as cnt")
                            .in("interface_id", ids)
                            .groupBy("interface_id"));
            Map<Long, Long> cntMap = new HashMap<>();
            for (Map<String, Object> row : cntRows) {
                Object iid = row.get("interface_id");
                Object cnt = row.get("cnt");
                if (iid != null) {
                    cntMap.put(Long.valueOf(iid.toString()), cnt == null ? 0L : Long.parseLong(cnt.toString()));
                }
            }
            records.forEach(r -> r.setCallCount(cntMap.getOrDefault(r.getId(), 0L)));
        }
        return PageResult.of(page);
    }

    @Override
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", interfaceMapper.selectCount(null));
        m.put("reqLoginCount", interfaceMapper.selectCount(
                new LambdaQueryWrapper<OpenInterface>().eq(OpenInterface::getReqLogin, 1)));
        m.put("enabledCount", interfaceMapper.selectCount(
                new LambdaQueryWrapper<OpenInterface>().eq(OpenInterface::getStatus, 1)));
        // 覆盖节点数(distinct node_id)
        List<OpenInterface> all = interfaceMapper.selectList(
                new LambdaQueryWrapper<OpenInterface>().select(OpenInterface::getNodeId).isNotNull(OpenInterface::getNodeId));
        m.put("nodeCount", all.stream().map(OpenInterface::getNodeId).filter(Objects::nonNull).distinct().count());
        m.put("totalCalls", callLogMapper.selectCount(null));
        LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();
        m.put("todayCalls", callLogMapper.selectCount(
                new LambdaQueryWrapper<OpenApiCallLog>().ge(OpenApiCallLog::getCreateTime, todayStart)));
        return m;
    }

    @Override
    public OpenInterface detail(Long id) {
        OpenInterface entity = interfaceMapper.selectById(id);
        if (entity == null) {
            throw new IllegalArgumentException("接口不存在: " + id);
        }
        return entity;
    }

    @Override
    public OpenInterface create(OpenInterface body) {
        validate(body);
        if (!StringUtils.hasText(body.getName())) {
            throw new IllegalArgumentException("接口名称不能为空");
        }
        body.setId(null);
        if (body.getReqLogin() == null) {
            body.setReqLogin(0);
        }
        if (body.getStatus() == null) {
            body.setStatus(1);
        }
        // 阶段14a: 签名开关默认关闭(旧系统无签名); adapterId<=0 视为未绑定
        if (body.getSignRequired() == null) {
            body.setSignRequired(0);
        }
        if (body.getAdapterId() != null && body.getAdapterId() <= 0) {
            body.setAdapterId(null);
        }
        if (!StringUtils.hasText(body.getSource())) {
            body.setSource("manual");
        }
        interfaceMapper.insert(body);
        return body;
    }

    @Override
    public OpenInterface update(Long id, OpenInterface body) {
        OpenInterface exist = detail(id);
        validate(body);
        if (StringUtils.hasText(body.getName())) {
            exist.setName(body.getName());
        }
        if (body.getCreator() != null) {
            exist.setCreator(body.getCreator());
        }
        if (body.getNodeId() != null) {
            exist.setNodeId(body.getNodeId());
        }
        if (body.getOldNodeId() != null) {
            exist.setOldNodeId(body.getOldNodeId());
        }
        if (body.getParamsJson() != null) {
            exist.setParamsJson(body.getParamsJson());
        }
        if (body.getDescription() != null) {
            exist.setDescription(body.getDescription());
        }
        if (body.getReqLogin() != null) {
            exist.setReqLogin(body.getReqLogin());
        }
        if (body.getStatus() != null) {
            exist.setStatus(body.getStatus());
        }
        // 阶段14a: 持久化签名开关与字段适配器绑定; adapterId=0 表示解绑(null)
        if (body.getSignRequired() != null) {
            exist.setSignRequired(body.getSignRequired());
        }
        boolean unbindAdapter = false;
        if (body.getAdapterId() != null) {
            if (body.getAdapterId() > 0) {
                exist.setAdapterId(body.getAdapterId());
            } else {
                // adapterId=0 表示解绑; updateById 默认 NOT_NULL 策略会忽略 null, 需显式 set null
                exist.setAdapterId(null);
                unbindAdapter = true;
            }
        }
        interfaceMapper.updateById(exist);
        if (unbindAdapter) {
            interfaceMapper.update(null, new LambdaUpdateWrapper<OpenInterface>()
                    .eq(OpenInterface::getId, id)
                    .set(OpenInterface::getAdapterId, null));
        }
        return exist;
    }

    @Override
    public void delete(Long id) {
        detail(id);
        interfaceMapper.deleteById(id);
    }

    @Override
    public void saveScript(Long id, String content) {
        OpenInterface exist = detail(id);
        exist.setScriptContent(content);
        interfaceMapper.updateById(exist);
    }

    @Override
    public void saveTemplate(Long id, String content) {
        OpenInterface exist = detail(id);
        exist.setTemplateContent(content);
        interfaceMapper.updateById(exist);
    }

    @Override
    public Map<String, Object> importLegacy(List<OpenInterface> list) {
        Map<String, Object> result = new LinkedHashMap<>();
        int total = list == null ? 0 : list.size();
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (list != null) {
            for (OpenInterface item : list) {
                try {
                    if (item.getOldId() == null) {
                        failed++;
                        errors.add("缺少 oldId: " + item.getName());
                        continue;
                    }
                    // 节点兜底: Python 已映射 nodeId; 若缺失则按 oldNodeId=sys_node.node_code 直查(跨模块解耦)
                    if (item.getNodeId() == null && item.getOldNodeId() != null) {
                        try {
                            List<Long> nodeIds = jdbcTemplate.queryForList(
                                    "SELECT id FROM sys_node WHERE node_code = ? AND deleted = 0 LIMIT 1",
                                    Long.class, String.valueOf(item.getOldNodeId()));
                            if (nodeIds != null && !nodeIds.isEmpty()) {
                                item.setNodeId(nodeIds.get(0));
                            }
                        } catch (Exception ne) {
                            log.warn("[9b-3] 节点兜底映射失败 oldNodeId={}: {}", item.getOldNodeId(), ne.getMessage());
                        }
                    }
                    if (item.getReqLogin() == null) {
                        item.setReqLogin(0);
                    }
                    if (item.getStatus() == null) {
                        item.setStatus(1);
                    }
                    item.setSource("legacy");
                    OpenInterface exist = interfaceMapper.selectOne(new LambdaQueryWrapper<OpenInterface>()
                            .eq(OpenInterface::getOldId, item.getOldId()).last("limit 1"));
                    if (exist == null) {
                        item.setId(null);
                        interfaceMapper.insert(item);
                        created++;
                    } else {
                        item.setId(exist.getId());
                        interfaceMapper.updateById(item);
                        updated++;
                    }
                } catch (Exception e) {
                    failed++;
                    errors.add("oldId=" + item.getOldId() + " " + e.getMessage());
                    log.warn("[9b-3] 接口导入失败 oldId={}: {}", item.getOldId(), e.getMessage());
                }
            }
        }
        result.put("total", total);
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        return result;
    }

    @Override
    public OpenInterface findByIdOrOld(Long idOrOld) {
        if (idOrOld == null) {
            return null;
        }
        OpenInterface entity = interfaceMapper.selectById(idOrOld);
        if (entity != null) {
            return entity;
        }
        return interfaceMapper.selectOne(new LambdaQueryWrapper<OpenInterface>()
                .eq(OpenInterface::getOldId, idOrOld).last("limit 1"));
    }

    /** 参数描述必须是合法 JSON 数组(旧 params 形如 [{param1_name,param1_type,param1_desc}]) */
    private void validate(OpenInterface body) {
        if (body == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        String params = body.getParamsJson();
        if (StringUtils.hasText(params)) {
            try {
                objectMapper.readTree(params);
            } catch (Exception e) {
                throw new IllegalArgumentException("接口参数(paramsJson)不是合法 JSON: " + e.getMessage());
            }
        }
        if (body.getReqLogin() != null && (body.getReqLogin() < 0 || body.getReqLogin() > 1)) {
            throw new IllegalArgumentException("reqLogin 只能为 0 或 1");
        }
        if (body.getStatus() != null && (body.getStatus() < 0 || body.getStatus() > 1)) {
            throw new IllegalArgumentException("status 只能为 0 或 1");
        }
    }
}
