package com.cmpp.business.subscription.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.subscription.entity.SubPushLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 推送审计日志 Mapper。
 *
 * @author licx 2026-12 全新重构
 */
@Mapper
public interface SubPushLogMapper extends BaseMapper<SubPushLog> {
}
