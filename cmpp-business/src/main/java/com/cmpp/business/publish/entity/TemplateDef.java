package com.cmpp.business.publish.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 发布模板(对应旧系统动态发布模板, 阶段1 新表 template_def)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1 仅存储 FreeMarker 模板文本与基础 CRUD; 阶段2 由 cmpp-publish 统一合并 dynamic/dynetty/dynweb/DynPlus(ADR-05),
 * 支持模板渲染、静态化、Redis 缓存与 1281 条旧路由兼容。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("template_def")
public class TemplateDef extends BaseEntity {

    /** 所属节点 ID */
    private Long nodeId;
    /** 模板编码(业务唯一) */
    private String templateCode;
    /** 模板名称 */
    private String templateName;
    /** 模板类型: page 页面 / block 片段 */
    private String templateType;
    /** FreeMarker 模板内容 */
    private String content;
    /** 状态: 0 草稿 1 启用 */
    private Integer status;
    /** 备注 */
    private String remark;
}
