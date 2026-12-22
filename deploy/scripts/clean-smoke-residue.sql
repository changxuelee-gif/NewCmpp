-- =====================================================================
-- CMPP 冒烟临时数据清理脚本 (P0-D, licx 2026-12-22)
-- 目的: 清理阶段10a/10c 本地冒烟遗留的 SMOKE10A/SMOKE10C 节点门户配置。
-- 安全原则:
--   1) 默认只执行 SELECT 预览(第 1 段), 不删除任何数据;
--   2) 确认预览无误后, 手动执行第 2 段(事务内 DELETE), 核对行数后再 COMMIT;
--   3) 仅匹配 node_code LIKE 'SMOKE%', 不触碰真实节点(如 19001/19002/19003)。
-- 执行方式(容器内):
--   docker exec -i cmpp-mysql mysql -uroot -p'Cmpp@2026' cmpp_new < deploy/scripts/clean-smoke-residue.sql
-- 注意: 生产库执行前务必先备份(见 deploy/scripts/backup-mysql.sh)。
-- =====================================================================

-- ---------- 第 1 段: 只读预览(默认执行) ----------
SELECT 'node_portal_config 待清理' AS target, id, node_code, node_name, create_time
FROM node_portal_config
WHERE node_code LIKE 'SMOKE%'
ORDER BY id;

SELECT 'sys_node 中 SMOKE 节点(若有)' AS target, id, node_code, node_name, create_time
FROM sys_node
WHERE node_code LIKE 'SMOKE%'
ORDER BY id;

-- 关联的用户-节点授权(若冒烟时写入, 一并预览; 表名以实际为准)
SELECT 'sys_user_node 关联 SMOKE 节点' AS target, un.id, un.user_id, un.node_id
FROM sys_user_node un
JOIN sys_node n ON n.id = un.node_id
WHERE n.node_code LIKE 'SMOKE%';

-- ---------- 第 2 段: 确认后执行(默认注释, 手动放开) ----------
-- 建议先: START TRANSACTION;  执行下面 DELETE, 用 SELECT ROW_COUNT() 核对, 再 COMMIT;
--
-- START TRANSACTION;
--
-- DELETE FROM node_portal_config
-- WHERE node_code LIKE 'SMOKE%';
--
-- DELETE un FROM sys_user_node un
--   JOIN sys_node n ON n.id = un.node_id
-- WHERE n.node_code LIKE 'SMOKE%';
--
-- DELETE FROM sys_node
-- WHERE node_code LIKE 'SMOKE%';
--
-- -- 核对影响行数符合预期后:
-- COMMIT;
-- -- 若有异常: ROLLBACK;
