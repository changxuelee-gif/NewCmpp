-- =====================================================================
-- 阶段18b 运行时脚本执行日志: 增加节点归属列 (licx 2026-12)
-- 对齐老系统 runtime/getScriptLog.jhtml 按 nodeId 检索脚本日志的操作链。
-- scr_script_exec_log 增加 node_id(新系统雪花主键), 运行时端点按节点授权过滤;
-- 历史行 node_id 为 NULL(阶段7 调试日志无节点归属), admin 可见全部, 普通用户按节点过滤。
-- 注意: ScriptDef.node_id 存的是旧节点编码(Integer 如 19001), 与本列雪花主键口径不同,
--       故不做自动回填, 新执行日志由调用方(运行时/设计时当前节点上下文)显式写入。
-- =====================================================================

ALTER TABLE scr_script_exec_log
    ADD COLUMN node_id BIGINT NULL COMMENT '所属节点雪花ID(阶段18b)' AFTER script_code;

CREATE INDEX idx_script_exec_log_node ON scr_script_exec_log (node_id);
