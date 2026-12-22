package com.cmpp.business.subscription.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.subscription.entity.SubSource;
import org.apache.ibatis.annotations.Mapper;

/**
 * 数据源 Mapper(旧 SourceMapper 的 get/insert/update/delete)。
 *
 * @author licx 2026-12 全新重构
 */
@Mapper
public interface SubSourceMapper extends BaseMapper<SubSource> {
}
