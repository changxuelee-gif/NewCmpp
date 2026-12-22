package com.cmpp.business.runtimecompat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.runtimecompat.entity.ProxyCallLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 代理调用审计 Mapper(阶段14b)。
 *
 * @author licx
 */
@Mapper
public interface ProxyCallLogMapper extends BaseMapper<ProxyCallLog> {
}
