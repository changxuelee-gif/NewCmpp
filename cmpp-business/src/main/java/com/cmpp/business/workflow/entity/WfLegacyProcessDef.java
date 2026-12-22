package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 旧 CMPP 自研工作流定义归档实体 (表 wf_legacy_process_def)
 * <p>
 * 开发者: licx 2026-12 阶段6
 * 来源: 旧库 fmdb.cmpp_wf_process_def(12 套图形编排流程, processDefInfo 为画布 JSON)。
 * 独立映射(不继承 BaseEntity): create_time 列存旧系统创建时间, 由迁移器显式写入,
 * 避免 MyBatis-Plus 自动填充覆盖历史时间。
 *
 * @author licx
 */
@Data
@TableName("wf_legacy_process_def")
public class WfLegacyProcessDef {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 旧 cmpp_wf_process_def.id */
    private Integer legacyId;

    private String processName;
    private String processTitle;
    private String processDesc;
    private String creator;

    /** 旧创建时间(映射 create_time) */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime recentModifyTime;

    private Integer nodeId;
    /** 旧状态: 1 在用 / 0 停用 / -1 历史停用 */
    private Integer status;
    private String authPath;

    /** processDefInfo 原始画布 JSON */
    private String rawJson;

    /** 迁移后 Flowable processKey, 如 migrated_wf_2 */
    private String migratedKey;
    private String deployId;
    private String processDefId;
    /** 0 未部署 1 已部署 */
    private Integer deployed;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime importTime;

    private Long createBy;
    private Long updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
    private Integer deleted;
}
