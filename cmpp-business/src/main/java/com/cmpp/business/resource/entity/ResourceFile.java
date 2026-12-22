package com.cmpp.business.resource.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 资源文件(对应旧库 cmpp_resource_file, 阶段1 新表 resource_file)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1 本地磁盘存储; 阶段2 切换 MinIO/OSS(ADR-06), storage_type 标记来源, file_url 统一访问地址。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("resource_file")
public class ResourceFile extends BaseEntity {

    /** 所属节点 ID */
    private Long nodeId;
    /** 所属文件夹 ID(对应旧 resource folder) */
    private Long folderId;
    /** 存储文件名(UUID + 扩展名) */
    private String fileName;
    /** 原始文件名 */
    private String originalName;
    /** 访问 URL(本地为 /upload/..., MinIO 为完整 URL) */
    private String fileUrl;
    /** 文件大小(字节) */
    private Long fileSize;
    /** MIME 类型 */
    private String contentType;
    /** 存储类型: local/minio/oss */
    private String storageType;
    /** 文件 MD5(阶段2 计算, 用于秒传/去重) */
    private String md5;

    // ===== 阶段9b-2 旧库 cmpp_resource_file 迁移对齐字段 =====
    /** 旧 fileID(迁移幂等键) */
    private Long oldId;
    /** 文件描述(旧 fileDesc) */
    private String fileDesc;
    /** 扩展名(旧 fileType, 如 .css/.js) */
    private String fileType;
    /** 旧远程分发地址(迁移保留; 新本地上传为空, 访问走 fileUrl) */
    private String distributionAddress;
    /** 作者(旧 author 文本; 新上传取登录人) */
    private String author;
    /** 旧 parentID(旧文件夹ID) */
    private Integer oldParentId;
    /** 旧 lastModify */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastModify;
    /** 旧 enabled 标志(1 活跃 / 0 逻辑删) */
    private Integer legacyEnabled;
}
