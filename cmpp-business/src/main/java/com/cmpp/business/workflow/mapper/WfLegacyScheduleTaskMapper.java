package com.cmpp.business.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.workflow.entity.WfLegacyScheduleTask;
import org.apache.ibatis.annotations.Mapper;

/** 旧定时调度任务归档 Mapper (阶段6) */
@Mapper
public interface WfLegacyScheduleTaskMapper extends BaseMapper<WfLegacyScheduleTask> {
}
