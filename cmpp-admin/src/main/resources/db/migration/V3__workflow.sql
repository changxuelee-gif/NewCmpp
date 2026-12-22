-- =====================================================================
-- CMPP 阶段2 工作流业务扩展表 (licx 2026-12)
-- 说明: Flowable 引擎自带 ACT_RE_*/ACT_RU_*/ACT_HI_* 等表, 由引擎在启动时
--       依据 flowable.database-schema-update=true 自动创建/更新;
--       本脚本仅创建 CMPP 侧的业务扩展表(流程定义绑定、审批流转记录)。
-- =====================================================================

-- 流程定义业务扩展: 关联 Flowable ACT_RE_PROCDEF, 绑定表单/节点与设计器 JSON
CREATE TABLE IF NOT EXISTS wf_process_ext (
    id              BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    process_def_id  VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 流程定义ID(ACT_RE_PROCDEF.ID_)',
    process_key     VARCHAR(128) NOT NULL COMMENT '流程定义 key',
    process_name    VARCHAR(200) DEFAULT NULL COMMENT '流程名称',
    form_id         BIGINT       DEFAULT NULL COMMENT '绑定的表单定义ID(form_def.id)',
    node_id         BIGINT       DEFAULT NULL COMMENT '所属频道节点ID',
    version         INT          DEFAULT 1 COMMENT '流程版本(Flowable 版本)',
    deploy_id       VARCHAR(64)  DEFAULT NULL COMMENT 'Flowable 部署ID(ACT_RE_DEPLOYMENT.ID_)',
    status          TINYINT      DEFAULT 1 COMMENT '状态: 1启用 0停用',
    designer_json   LONGTEXT     DEFAULT NULL COMMENT '可视化设计器 JSON(后续 bpmn-js 落地)',
    create_by       BIGINT       DEFAULT NULL COMMENT '创建人',
    create_time     DATETIME     DEFAULT NULL COMMENT '创建时间',
    update_by       BIGINT       DEFAULT NULL COMMENT '更新人',
    update_time     DATETIME     DEFAULT NULL COMMENT '更新时间',
    deleted         TINYINT      DEFAULT 0 COMMENT '逻辑删除: 0未删 1已删',
    PRIMARY KEY (id),
    KEY idx_wf_ext_key (process_key),
    KEY idx_wf_ext_form (form_id),
    KEY idx_wf_ext_node (node_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作流流程定义业务扩展表';

-- 审批流转记录: 每次同意/驳回/终止落一条, 用于审批时间线与审计
CREATE TABLE IF NOT EXISTS wf_approval_record (
    id                  BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    process_instance_id VARCHAR(64)   NOT NULL COMMENT 'Flowable 流程实例ID',
    task_id             VARCHAR(64)    DEFAULT NULL COMMENT 'Flowable 任务ID',
    task_name           VARCHAR(200)  DEFAULT NULL COMMENT '审批节点名称',
    process_def_id      VARCHAR(64)   DEFAULT NULL COMMENT '流程定义ID',
    business_key        VARCHAR(128)  DEFAULT NULL COMMENT '业务键(如 form_data.id / content.id)',
    approver_id         VARCHAR(64)   DEFAULT NULL COMMENT '审批人ID(Sa-Token 登录ID)',
    approver_name       VARCHAR(100)  DEFAULT NULL COMMENT '审批人姓名(冗余展示)',
    action              VARCHAR(20)   NOT NULL COMMENT '动作: APPROVE同意 / REJECT驳回 / TERMINATE终止',
    comment             VARCHAR(1000) DEFAULT NULL COMMENT '审批意见',
    create_by           BIGINT        DEFAULT NULL COMMENT '创建人',
    create_time         DATETIME      DEFAULT NULL COMMENT '创建时间',
    update_by           BIGINT        DEFAULT NULL COMMENT '更新人',
    update_time         DATETIME      DEFAULT NULL COMMENT '更新时间',
    deleted             TINYINT       DEFAULT 0 COMMENT '逻辑删除: 0未删 1已删',
    PRIMARY KEY (id),
    KEY idx_wf_rec_inst (process_instance_id),
    KEY idx_wf_rec_biz (business_key),
    KEY idx_wf_rec_approver (approver_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作流审批流转记录表';
