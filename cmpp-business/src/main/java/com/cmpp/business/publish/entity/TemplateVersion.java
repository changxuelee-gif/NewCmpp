package com.cmpp.business.publish.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 发布模板版本快照(阶段8)。
 * <p>开发者: licx 2026-12。模板每次保存生成一条快照, 支持版本列表与一键回滚(回滚=复制为新版本)。</p>
 *
 * @author licx
 */
@Data
@TableName("template_version")
public class TemplateVersion {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 模板 ID */
    private Long templateId;
    /** 版本号(模板内递增) */
    private Integer versionNo;
    /** 模板编码(快照冗余) */
    private String templateCode;
    /** 模板名称(快照冗余) */
    private String templateName;
    /** 该版本 FreeMarker 模板内容 */
    private String content;
    /** 变更说明 */
    private String changeNote;
    /** 创建人 */
    private Long createBy;
    /** 创建时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
