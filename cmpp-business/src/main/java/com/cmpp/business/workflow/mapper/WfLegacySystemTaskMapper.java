package com.cmpp.business.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.workflow.entity.WfLegacySystemTask;
import org.apache.ibatis.annotations.Mapper;

/** 旧后台异步任务归档 Mapper (阶段6) */
@Mapper
public interface WfLegacySystemTaskMapper extends BaseMapper<WfLegacySystemTask> {
}
