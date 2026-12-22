package com.cmpp.business.resource.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 资源文件夹(阶段9b-2)
 * <p>
 * 对齐旧库 cmpp_resource_folder(folderID/folderName/folderPath/parentID/
 * distributionEnabled/distributionPath/author/creationTime/nodeid)。
 * 新系统使用雪花主键 id, oldId 保存旧 folderID 作为迁移幂等键;
 * parentId 为新文件夹主键(0=根), oldParentId 冗余旧父ID便于溯源。
 * 开发者: licx 2026-12 全新重构。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("resource_folder")
public class ResourceFolder extends BaseEntity {

    /** 旧 cmpp_resource_folder.folderID(迁移幂等键) */
    private Long oldId;

    /** 所属节点 sys_node.id */
    private Long nodeId;

    /** 旧 nodeid 冗余 */
    private Long oldNodeId;

    /** 文件夹名称 */
    private String folderName;

    /** 旧 URL 路径, 如 /upload/2022_11/ */
    private String folderPath;

    /** 父文件夹新 ID, 0=根 */
    private Long parentId;

    /** 旧 parentID 冗余 */
    private Integer oldParentId;

    /** 是否分发子项(旧 distributionEnabled) */
    private Boolean distributionEnabled;

    /** 旧分发域名路径 */
    private String distributionPath;

    /** 创建人(旧 author 文本) */
    private String author;
}
