package com.cmpp.business.subscription.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据订阅-数据源(对应旧库 cmpp_source)。
 * <p>旧模型 Source: name/formId/fieldList(text)/nodeid/des; 新系统绑定 form_def.id,
 * fieldList 以 JSON 文本承载字段清单 [{field,type,title}], 并保留 old_id/old_form_id 幂等迁移。</p>
 *
 * @author licx 2026-12 全新重构
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sub_source")
public class SubSource extends BaseEntity {

    /** 旧库 cmpp_source.id(迁移幂等键) */
    private Long oldId;
    /** 新频道节点 ID */
    private Long nodeId;
    /** 旧节点 ID */
    private Integer oldNodeId;
    /** 数据源名称 */
    private String name;
    /** 绑定表单定义 ID(form_def.id) */
    private Long formId;
    /** 旧表单 ID(cmpp_formconfig.id) */
    private Integer oldFormId;
    /** 推送字段清单 JSON: [{field,type,title}] */
    private String fieldList;
    /** 数据源描述(旧 des) */
    private String description;
    /** 来源: manual 手工 / legacy 旧库迁移 */
    private String source;
}
