-- =====================================================================
-- CMPP 阶段9a 修复迁移 V10
-- 开发者: licx 2026-12
-- 问题: sched_task.task_code 上的唯一索引 uk_task_code 未包含逻辑删除列 deleted,
--       任务被逻辑删除(deleted=1)后, 同编码仍占用唯一索引, 导致无法重建;
--       且与"删除后编码可复用"的业务预期冲突。
-- 方案: 数据库层改为普通索引 idx_task_code; 业务唯一性由 SchedTaskService
--       在未删除(deleted=0)范围内校验(create/update 排除自身)。
-- 说明: 全新环境 V9 先建 uk_task_code, 本迁移再 DROP 并改为普通索引, 最终态一致。
-- =====================================================================

ALTER TABLE `sched_task` DROP INDEX `uk_task_code`;
ALTER TABLE `sched_task` ADD INDEX `idx_task_code` (`task_code`);
