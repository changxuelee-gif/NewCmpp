package com.cmpp.business.form.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 表单定义(对应旧库 cmpp_formconfig, 阶段1 新表 form_def)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 旧系统 416 个表单、5839 个字段, 配置为两代 JSON; 新系统阶段1 用 config_json 承载设计器 JSON,
 * 字段级元数据阶段2 拆 form_field 表; 数据采用 JSON 混合存储(ADR-02), 可选物理表(PHYSICAL)走 Flyway DDL。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("form_def")
public class FormDef extends BaseEntity {

    /** 所属频道节点 ID */
    private Long nodeId;
    /** 表单编码(业务唯一, 迁移时对齐旧 formId) */
    private String formCode;
    /** 表单名称 */
    private String formName;
    /** 可选物理表名(PHYSICAL 模式; JSON 模式为空) */
    private String tableName;
    /** 存储模式: JSON(通用 JSON 表, 默认) / PHYSICAL(动态物理表, 路线B 平滑兼容) */
    private String storageMode;
    /** 来源: manual 手工创建 / legacy 旧库 cmpp_formconfig 迁移 */
    private String source;
    /** 表单设计器配置 JSON(字段/布局/校验/列表/视图) */
    private String configJson;
    /** 状态: 0 草稿 1 已发布 */
    private Integer status;
    /** 配置版本号(每次发布递增) */
    private Integer version;
    /** 备注 */
    private String remark;
}
