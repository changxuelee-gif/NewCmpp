package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 旧工作流附属表通用 JSON 归档实体 (表 wf_legacy_archive)
 * <p>
 * 开发者: licx 2026-12 阶段6
 * 覆盖: cmpp_wf_activity_def(61 活动) / cmpp_wf_plugin_def(155 插件) /
 *       cmpp_wf_plugin_status(0) / cmpp_wf_process_context(0 在途实例上下文)。
 * 一张表按 (legacy_table, legacy_id) 唯一, 整行原始 JSON 落 payload_json, 保证不丢历史。
 *
 * @author licx
 */
@Data
@TableName("wf_legacy_archive")
public class WfLegacyArchive {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 来源旧表名 */
    private String legacyTable;
    /** 旧表主键(字符串) */
    private String legacyId;
    /** 整行原始 JSON */
    private String payloadJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime importTime;

    private Long createBy;
    private Long updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
    private Integer deleted;
}
