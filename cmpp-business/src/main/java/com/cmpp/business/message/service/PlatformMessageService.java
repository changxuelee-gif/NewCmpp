package com.cmpp.business.message.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.message.entity.PlatformMessage;
import com.cmpp.business.message.mapper.PlatformMessageMapper;
import com.cmpp.common.result.PageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 站内消息 / 公告服务(阶段9b-1)。
 * <p>
 * 对齐旧 MessageAction: 发送时默认 7 天过期(旧逻辑 enddate=createdate+10080 秒),
 * 按节点拉取未过期消息; 迁移按 legacy_id 幂等。开发者: licx 2026-12。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformMessageService {

    private final PlatformMessageMapper messageMapper;

    /** 分页查询(标题/节点/状态/仅有效) */
    public PageResult<PlatformMessage> page(long pageNum, long pageSize, String title,
                                             Long nodeId, Integer status, Boolean activeOnly) {
        Page<PlatformMessage> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<PlatformMessage> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(title)) {
            qw.like(PlatformMessage::getTitle, title);
        }
        if (nodeId != null) {
            qw.eq(PlatformMessage::getNodeId, nodeId);
        }
        if (status != null) {
            qw.eq(PlatformMessage::getStatus, status);
        }
        if (Boolean.TRUE.equals(activeOnly)) {
            qw.eq(PlatformMessage::getStatus, 0);
            qw.and(w -> w.isNull(PlatformMessage::getExpireTime)
                    .or().gt(PlatformMessage::getExpireTime, LocalDateTime.now()));
        }
        qw.orderByDesc(PlatformMessage::getCreateTime);
        messageMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    public PlatformMessage getById(Long id) {
        return messageMapper.selectById(id);
    }

    /** 发送消息: 补创建人/来源/状态, 按 expireDays 计算过期时间 */
    public void send(PlatformMessage msg) {
        msg.setId(null);
        msg.setSource("manual");
        msg.setStatus(0);
        if (!StringUtils.hasText(msg.getCreator())) {
            try {
                msg.setCreator(StpUtil.getLoginIdAsString());
            } catch (Exception ignore) {
                // 未登录上下文(如迁移/定时)时留空
            }
        }
        if (msg.getExpireTime() == null && msg.getExpireDays() != null && msg.getExpireDays() > 0) {
            msg.setExpireTime(LocalDateTime.now().plusDays(msg.getExpireDays()));
        }
        messageMapper.insert(msg);
    }

    /** 修改消息(不允许经此接口篡改来源/迁移键) */
    public void update(PlatformMessage msg) {
        if (msg.getId() == null) {
            throw new IllegalArgumentException("消息ID为空");
        }
        msg.setSource(null);
        msg.setLegacyId(null);
        messageMapper.updateById(msg);
    }

    public void remove(Long id) {
        messageMapper.deleteById(id);
    }

    /** 按节点拉取有效消息(nodeId 为空=全局; 同时包含 node_id 为空的全局公告) */
    public List<PlatformMessage> activeList(Long nodeId, int limit) {
        LambdaQueryWrapper<PlatformMessage> qw = new LambdaQueryWrapper<>();
        qw.eq(PlatformMessage::getStatus, 0);
        if (nodeId != null) {
            qw.and(w -> w.eq(PlatformMessage::getNodeId, nodeId).or().isNull(PlatformMessage::getNodeId));
        }
        qw.and(w -> w.isNull(PlatformMessage::getExpireTime)
                .or().gt(PlatformMessage::getExpireTime, LocalDateTime.now()));
        qw.orderByDesc(PlatformMessage::getCreateTime);
        qw.last("limit " + Math.max(1, Math.min(limit, 100)));
        return messageMapper.selectList(qw);
    }

    /** 旧 cmpp_message 幂等导入: 按 legacy_id 命中则更新, 否则新增 */
    public Map<String, Object> importLegacy(List<PlatformMessage> items) {
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (items == null) {
            items = Collections.emptyList();
        }
        for (int i = 0; i < items.size(); i++) {
            PlatformMessage it = items.get(i);
            try {
                if (it.getLegacyId() == null) {
                    failed++;
                    errors.add("第" + (i + 1) + "条缺少 legacyId");
                    continue;
                }
                PlatformMessage exist = messageMapper.selectOne(new LambdaQueryWrapper<PlatformMessage>()
                        .eq(PlatformMessage::getLegacyId, it.getLegacyId())
                        .last("limit 1"));
                it.setSource("legacy");
                it.setStatus(0);
                if (exist == null) {
                    it.setId(null);
                    messageMapper.insert(it);
                    created++;
                } else {
                    it.setId(exist.getId());
                    messageMapper.updateById(it);
                    updated++;
                }
            } catch (Exception e) {
                failed++;
                errors.add("第" + (i + 1) + "条: " + e.getMessage());
                log.warn("[站内消息迁移] 第{}条失败: {}", i + 1, e.getMessage());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        return result;
    }
}
