package com.cmpp.business.form.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 表单定义版本快照(阶段2)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 每次在设计器点击"发布"时写入一条, 保存当时的 configJson, 支持版本回溯/对比/回滚(阶段3)。
 * 对应总体方案 4.1 的 form_def_version。
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("form_def_version")
public class FormDefVersion extends BaseEntity {

    /** 表单定义 ID */
    private Long formId;

    /** 发布版本号(与 form_def.version 对齐) */
    private Integer version;

    /** 该版本设计器 JSON 快照 */
    private String configJson;

    /** 发布人(登录账号或用户 ID 字符串) */
    private String publishBy;

    /** 发布时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime publishTime;
}
