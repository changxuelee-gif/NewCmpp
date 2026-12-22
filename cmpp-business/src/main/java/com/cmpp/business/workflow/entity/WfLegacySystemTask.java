package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 旧后台异步任务归档实体 (表 wf_legacy_system_task)
 * <p>
 * 开发者: licx 2026-12 阶段6
 * 来源: 旧库 cmpp_systask(807 条), 如表单索引创建/数据处理等后台任务执行历史。
 *
 * @author licx
 */
@Data
@TableName("wf_legacy_system_task")
public class WfLegacySystemTask {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Integer legacyId;
    private String taskName;
    /** 任务参数 JSON */
    private String data;
    private Integer action;
    /** 旧状态: 0 失败 / 1 成功 等 */
    private Integer status;
    private String remark;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;

    private String creator;
    private Integer formId;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime importTime;

    private Long createBy;
    private Long updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
    private Integer deleted;
}
