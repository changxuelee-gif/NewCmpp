-- =====================================================================
-- 阶段14h: 流程实例监控分页 SQL 下推 —— wf_process_ext 关联索引
-- 开发者: licx 2026-12 全新重构
-- 背景:
--   实例监控列表(ACT_HI_PROCINST)按节点过滤时, 需经
--   wf_process_ext.process_def_id -> node_id 反查实例所属节点
--   (口径与 WorkflowServiceImpl.resolveNodeIdByPdId 一致)。
--   原表仅有 idx_wf_ext_node(node_id) 单列索引, 按 process_def_id
--   反查会全表扫描; 补 (process_def_id, node_id) 联合索引, 同时覆盖
--   "按定义反查节点" 与 "按节点过滤定义" 两类访问。
-- 说明:
--   1) Flyway 仅执行一次, 纯新增索引、不改动任何业务数据, 可安全回滚
--      (回滚: ALTER TABLE wf_process_ext DROP INDEX idx_wf_ext_defid_node;);
--   2) 保留既有 idx_wf_ext_node, 不删除, 避免影响按 node_id 的既有查询;
--   3) MySQL 8.0 不支持 CREATE INDEX IF NOT EXISTS, 由 Flyway 版本号保证幂等。
-- =====================================================================

ALTER TABLE wf_process_ext
    ADD INDEX idx_wf_ext_defid_node (process_def_id, node_id);
