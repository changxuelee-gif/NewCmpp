package com.cmpp.business.form.xlist.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * XList 列表配置版本快照(复刻旧 ListConfigAction.saveListConfig -> VersionHelper2)。
 * <p>开发者: licx 2026-12 全新重构</p>
 * 旧系统每次保存列表配置都以 key=nodeId_formId_listId_list 写一条版本, 设计器"历史记录"可回滚;
 * 新系统用独立版本表承载, 回滚=把快照 config_json 复制为当前配置并再写一条新版本。
 */
@Data
@TableName("form_list_config_version")
public class FormListConfigVersion implements Serializable {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属节点 ID */
    private Long nodeId;

    /** form_list_config.id */
    private Long listConfigId;

    /** 版本号(递增) */
    private Integer versionNo;

    /** 该版本配置快照 JSON */
    private String configJson;

    /** 操作人 ID */
    private Long createBy;

    /** 保存时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
