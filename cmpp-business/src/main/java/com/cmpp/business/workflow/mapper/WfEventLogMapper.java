package com.cmpp.business.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.workflow.entity.WfEventLog;
import org.apache.ibatis.annotations.Mapper;

/** 工作流运行时事件日志 Mapper (阶段6) */
@Mapper
public interface WfEventLogMapper extends BaseMapper<WfEventLog> {
}
