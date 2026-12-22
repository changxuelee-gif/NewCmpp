package com.cmpp.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工作流流程定义业务扩展实体 (表 wf_process_ext)
 * <p>
 * 开发者: licx 2026-12 阶段2
 * Flowable 自带 ACT_RE_PROCDEF 存引擎侧定义; 本表存 CMPP 业务绑定(表单/节点/设计器JSON)。
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_process_ext")
public class WfProcessExt extends BaseEntity {

    /** Flowable 流程定义 ID */
    private String processDefId;

    /** 流程定义 key(如 employee_approval) */
    private String processKey;

    /** 流程名称 */
    private String processName;

    /** 绑定的表单定义 ID */
    private Long formId;

    /** 所属频道节点 ID */
    private Long nodeId;

    /** 流程版本 */
    private Integer version;

    /** Flowable 部署 ID */
    private String deployId;

    /** 状态: 1 启用 0 停用 */
    private Integer status;

    /** 可视化设计器 JSON(后续 bpmn-js) */
    private String designerJson;

    /** 来源: manual 新建设计 / legacy 旧系统迁移 (阶段6) */
    private String source;

    /** 旧 cmpp_wf_process_def.id (阶段6) */
    private Integer legacyDefId;

    /** 旧节点 ID(cmpp_node.id) (阶段6) */
    private Integer legacyNodeId;

    /** 冗余候选组(逗号分隔 role_code) (阶段6) */
    private String candidateGroups;

    /** 是否含会签多实例: 0 否 1 是 (阶段6) */
    private Integer multiInstance;

    /** 绑定表单名称(冗余展示) (阶段6) */
    private String bindFormName;
}
