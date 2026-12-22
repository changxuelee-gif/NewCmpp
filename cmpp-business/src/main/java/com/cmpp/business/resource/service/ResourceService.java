package com.cmpp.business.resource.service;

import com.cmpp.business.resource.entity.ResourceFile;
import com.cmpp.business.resource.entity.ResourceFolder;
import com.cmpp.common.result.PageResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 资源文件服务(阶段9b-2 增强)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1 本地磁盘上传; 阶段9b-2 增加文件夹归类、MD5 秒传、元数据编辑、
 * 在线文本编辑、旧 cmpp_resource_file/folder 幂等迁移。
 */
public interface ResourceService {

    /** 上传文件到本地存储并写入资源记录(MD5 秒传去重物理文件) */
    ResourceFile store(MultipartFile file, Long nodeId, Long folderId);

    /** 分页查询资源(关键字/文件夹/节点/类型/来源) */
    PageResult<ResourceFile> page(long pageNum, long pageSize, String keyword, Long folderId,
                                  Long nodeId, String fileType, String source);

    /** 资源详情 */
    ResourceFile getById(Long id);

    /** 删除资源记录(逻辑删除; 物理文件保留, 与阶段1 一致) */
    void delete(Long id);

    /** 更新元数据: 原始文件名/描述/所属文件夹(移动) */
    ResourceFile updateMeta(Long id, String originalName, String fileDesc, Long folderId);

    /** 读取本地文本资源内容(仅 /upload 本地文件, 限 2MB) */
    String readContent(Long id);

    /** 保存本地文本资源内容(写回磁盘) */
    void writeContent(Long id, String content);

    /** 资源库概览统计(文件数/总大小/文件夹数/旧库迁移数) */
    Map<String, Object> stats();

    /** 旧 cmpp_resource_folder + cmpp_resource_file 幂等导入(先文件夹后文件) */
    Map<String, Object> importLegacy(List<ResourceFolder> folders, List<ResourceFile> files);
}
