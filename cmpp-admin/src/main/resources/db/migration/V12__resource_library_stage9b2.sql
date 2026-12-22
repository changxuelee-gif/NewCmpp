-- =====================================================================
-- CMPP 阶段9b-2 资源库: 文件夹树 + 资源文件扩展旧库迁移字段
-- 开发者: licx 2026-12 全新重构
-- 旧库来源: cmpp_resource_folder(217) / cmpp_resource_file(620)
-- 说明:
--   1) 新建 resource_folder 承接旧 cmpp_resource_folder, 新雪花主键 + 审计五列;
--   2) resource_file(阶段1 本地资源表) 增加 old_id/file_desc/file_type/distribution_address/
--      author/old_parent_id/last_modify/legacy_enabled 等旧库对齐字段, 用于全量迁移与溯源;
--   3) 旧文件实体在远程 CDN/分发服务器, 迁移仅搬运元数据与 distributionAddress,
--      不搬运二进制(阶段10 独立服务切换时再评估对象存储迁移)。
-- =====================================================================

-- 1) 资源文件夹(对齐旧 cmpp_resource_folder)
CREATE TABLE IF NOT EXISTS `resource_folder` (
  `id` BIGINT NOT NULL COMMENT '新主键(雪花)',
  `old_id` BIGINT NULL COMMENT '旧 cmpp_resource_folder.folderID(迁移幂等键)',
  `node_id` BIGINT NULL COMMENT '所属节点 sys_node.id',
  `old_node_id` BIGINT NULL COMMENT '旧 nodeid 冗余(19001/79005/79007)',
  `folder_name` VARCHAR(255) NULL COMMENT '文件夹名称',
  `folder_path` VARCHAR(1024) NULL COMMENT '旧 URL 路径, 如 /upload/2022_11/',
  `parent_id` BIGINT NOT NULL DEFAULT 0 COMMENT '父文件夹新ID, 0=根',
  `old_parent_id` INT NULL COMMENT '旧 parentID 冗余',
  `distribution_enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否分发子项(旧 distributionEnabled)',
  `distribution_path` VARCHAR(300) NULL COMMENT '旧分发域名路径, 如 p1.renbenzhihui.com/upload/2022_11/',
  `author` VARCHAR(64) NULL COMMENT '创建人(旧 author)',
  `create_by` BIGINT NULL COMMENT '创建人ID',
  `create_time` DATETIME NULL COMMENT '创建时间',
  `update_by` BIGINT NULL COMMENT '更新人ID',
  `update_time` DATETIME NULL COMMENT '更新时间',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 0否 1是',
  PRIMARY KEY (`id`),
  KEY `idx_rf_old_id` (`old_id`),
  KEY `idx_rf_node_parent` (`node_id`, `parent_id`),
  KEY `idx_rf_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='资源文件夹(阶段9b-2)';

-- 2) resource_file 扩展旧库字段(Flyway 仅执行一次)
ALTER TABLE `resource_file`
  ADD COLUMN `old_id` BIGINT NULL COMMENT '旧 cmpp_resource_file.fileID(迁移幂等键)' AFTER `id`,
  ADD COLUMN `file_desc` VARCHAR(300) NULL COMMENT '文件描述(旧 fileDesc)' AFTER `original_name`,
  ADD COLUMN `file_type` VARCHAR(20) NULL COMMENT '扩展名(旧 fileType, 如 .css/.js)' AFTER `content_type`,
  ADD COLUMN `distribution_address` VARCHAR(300) NULL COMMENT '旧远程分发地址(迁移保留, 新本地上传为空)' AFTER `file_url`,
  ADD COLUMN `author` VARCHAR(64) NULL COMMENT '作者(旧 author; 新上传取登录人)' AFTER `storage_type`,
  ADD COLUMN `old_parent_id` INT NULL COMMENT '旧 parentID(旧文件夹ID)' AFTER `folder_id`,
  ADD COLUMN `last_modify` DATETIME NULL COMMENT '旧 lastModify' AFTER `update_time`,
  ADD COLUMN `legacy_enabled` TINYINT(1) NULL COMMENT '旧 enabled 标志(1活跃 0逻辑删)' AFTER `deleted`,
  ADD KEY `idx_rfile_old_id` (`old_id`),
  ADD KEY `idx_rfile_folder` (`folder_id`),
  ADD KEY `idx_rfile_node` (`node_id`);
