package com.cmpp.business.openapi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.openapi.entity.OpenApiCallLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 开放接口调用审计日志 Mapper(阶段 9b-3)。
 *
 * @author licx
 */
@Mapper
public interface OpenApiCallLogMapper extends BaseMapper<OpenApiCallLog> {
}
