package com.cmpp.business.subscription.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.subscription.entity.SubSubscription;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订阅 Mapper(旧 SourceMapper 的 getSubscribeList/insertSubscribe/updateSubscribe/
 * updateSubscribeStatus/deleteSubscribe)。
 *
 * @author licx 2026-12 全新重构
 */
@Mapper
public interface SubSubscriptionMapper extends BaseMapper<SubSubscription> {
}
