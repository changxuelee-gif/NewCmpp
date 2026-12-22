package com.cmpp.business.resource.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.resource.entity.ResourceFile;
import com.cmpp.business.resource.entity.ResourceFolder;
import com.cmpp.business.resource.mapper.ResourceFileMapper;
import com.cmpp.business.resource.service.ResourceFolderService;
import com.cmpp.business.resource.service.ResourceService;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 资源文件服务实现(阶段9b-2 增强)
 * <p>
 * 存储目录: ${cmpp.upload.dir}/yyyy/MM/dd/uuid.ext; 访问前缀 /upload/**(见 ResourceWebConfig)。
 * MD5 秒传: 相同 MD5 复用物理文件, 但仍按本次 folder/node 新建一条资源记录以保证归属正确。
 * 旧库迁移: storageType=legacy, 保留 distributionAddress/oldId/author 等溯源字段。
 * 开发者: licx 2026-12。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceServiceImpl implements ResourceService {

    private final ResourceFileMapper resourceFileMapper;
    private final ResourceFolderService resourceFolderService;

    @Value("${cmpp.upload.dir:./data/upload}")
    private String uploadDir;

    @Override
    public ResourceFile store(MultipartFile file, Long nodeId, Long folderId) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ResultCode.FILE_UPLOAD_FAILED, "上传文件为空");
        }
        String originalName = file.getOriginalFilename();
        String ext = "";
        if (originalName != null && originalName.contains(".")) {
            ext = originalName.substring(originalName.lastIndexOf('.'));
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ResultCode.FILE_UPLOAD_FAILED, "读取上传文件失败");
        }
        String md5 = DigestUtils.md5DigestAsHex(bytes);

        // MD5 秒传: 命中已有物理文件则复用存储路径, 不重复落盘
        ResourceFile reuse = resourceFileMapper.selectOne(new LambdaQueryWrapper<ResourceFile>()
                .eq(ResourceFile::getMd5, md5).last("limit 1"));
        String storedName;
        String fileUrl;
        if (reuse != null && StringUtils.hasText(reuse.getFileUrl())) {
            storedName = reuse.getFileName();
            fileUrl = reuse.getFileUrl();
        } else {
            String datePath = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy/MM/dd"));
            storedName = UUID.randomUUID().toString().replace("-", "") + ext;
            Path targetDir = Paths.get(uploadDir, datePath).toAbsolutePath().normalize();
            Path targetFile = targetDir.resolve(storedName);
            try {
                Files.createDirectories(targetDir);
                Files.write(targetFile, bytes);
            } catch (IOException e) {
                log.error("文件保存失败: {}", targetFile, e);
                throw new BusinessException(ResultCode.FILE_UPLOAD_FAILED);
            }
            fileUrl = "/upload/" + datePath + "/" + storedName;
        }

        ResourceFile record = new ResourceFile();
        record.setNodeId(nodeId == null ? CommonConstants.DEFAULT_NODE_ID : nodeId);
        record.setFolderId(folderId);
        record.setFileName(storedName);
        record.setOriginalName(originalName);
        record.setFileUrl(fileUrl);
        record.setFileSize((long) bytes.length);
        record.setContentType(file.getContentType());
        record.setStorageType("local");
        record.setMd5(md5);
        record.setAuthor(currentLogin());
        resourceFileMapper.insert(record);
        log.info("[CMPP] 文件上传成功: id={}, url={}, size={}, md5={}, 秒传={}",
                record.getId(), fileUrl, bytes.length, md5, reuse != null);
        return record;
    }

    @Override
    public PageResult<ResourceFile> page(long pageNum, long pageSize, String keyword, Long folderId,
                                         Long nodeId, String fileType, String source) {
        Page<ResourceFile> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ResourceFile> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            qw.and(w -> w.like(ResourceFile::getOriginalName, keyword)
                    .or().like(ResourceFile::getFileName, keyword)
                    .or().like(ResourceFile::getFileDesc, keyword));
        }
        if (folderId != null) {
            // 阶段18a: folderId=0 约定为"根目录", 匹配 folder_id 为空或 0; 其余为精确文件夹
            if (folderId == 0L) {
                qw.and(w -> w.isNull(ResourceFile::getFolderId).or().eq(ResourceFile::getFolderId, 0L));
            } else {
                qw.eq(ResourceFile::getFolderId, folderId);
            }
        }
        if (nodeId != null) {
            qw.eq(ResourceFile::getNodeId, nodeId);
        }
        if (StringUtils.hasText(fileType)) {
            String ft = fileType.trim().toLowerCase();
            if (!ft.startsWith(".")) {
                ft = "." + ft;
            }
            qw.eq(ResourceFile::getFileType, ft);
        }
        if ("legacy".equalsIgnoreCase(source)) {
            qw.isNotNull(ResourceFile::getOldId);
        } else if ("local".equalsIgnoreCase(source)) {
            qw.isNull(ResourceFile::getOldId);
        }
        qw.orderByDesc(ResourceFile::getId);
        resourceFileMapper.selectPage(page, qw);
        return PageResult.of(page);
    }

    @Override
    public ResourceFile getById(Long id) {
        ResourceFile file = resourceFileMapper.selectById(id);
        if (file == null) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND);
        }
        return file;
    }

    @Override
    public void delete(Long id) {
        // 阶段1/9b-2 均为逻辑删除; 物理文件保留在磁盘, 后续对象存储阶段再同步清理
        resourceFileMapper.deleteById(id);
    }

    @Override
    public ResourceFile updateMeta(Long id, String originalName, String fileDesc, Long folderId) {
        ResourceFile file = getById(id);
        if (StringUtils.hasText(originalName)) {
            file.setOriginalName(originalName.trim());
        }
        if (fileDesc != null) {
            file.setFileDesc(fileDesc);
        }
        if (folderId != null) {
            file.setFolderId(folderId);
        }
        resourceFileMapper.updateById(file);
        return file;
    }

    @Override
    public String readContent(Long id) {
        ResourceFile file = getById(id);
        Path physical = resolveLocalPath(file);
        if (physical == null) {
            if (StringUtils.hasText(file.getDistributionAddress())) {
                throw new BusinessException(ResultCode.PARAM_ERROR,
                        "该资源为旧远程分发文件, 本地无副本, 请通过分发地址访问: " + file.getDistributionAddress());
            }
            throw new BusinessException(ResultCode.PARAM_ERROR, "该资源不支持在线文本编辑");
        }
        try {
            long size = Files.size(physical);
            if (size > 2L * 1024 * 1024) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "文本文件超过 2MB, 不支持在线编辑");
            }
            return Files.readString(physical, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND, "读取文件内容失败");
        }
    }

    @Override
    public void writeContent(Long id, String content) {
        ResourceFile file = getById(id);
        Path physical = resolveLocalPath(file);
        if (physical == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "仅本地存储的文本资源支持在线保存");
        }
        try {
            Files.writeString(physical, content == null ? "" : content, StandardCharsets.UTF_8);
            file.setFileSize((long) (content == null ? 0 : content.getBytes(StandardCharsets.UTF_8).length));
            file.setLastModify(LocalDateTime.now());
            resourceFileMapper.updateById(file);
        } catch (IOException e) {
            throw new BusinessException(ResultCode.FILE_UPLOAD_FAILED, "保存文件内容失败");
        }
    }

    /** 解析 /upload/** 对应的本地磁盘路径; 非本地文件返回 null */
    private Path resolveLocalPath(ResourceFile file) {
        String url = file.getFileUrl();
        if (!StringUtils.hasText(url) || !url.startsWith("/upload/")) {
            return null;
        }
        String rel = url.substring("/upload/".length());
        Path p = Paths.get(uploadDir).toAbsolutePath().normalize().resolve(rel).normalize();
        return Files.exists(p) ? p : null;
    }

    @Override
    public Map<String, Object> stats() {
        long fileCount = resourceFileMapper.selectCount(null);
        long legacyCount = resourceFileMapper.selectCount(new LambdaQueryWrapper<ResourceFile>()
                .isNotNull(ResourceFile::getOldId));
        long folderCount = resourceFolderService.count();
        // 全量求和 file_size(资源元数据量级小, 620 条; 避免自定义 SQL 别名兼容问题)
        List<ResourceFile> all = resourceFileMapper.selectList(
                new LambdaQueryWrapper<ResourceFile>().select(ResourceFile::getFileSize));
        long totalSize = all.stream()
                .mapToLong(f -> f.getFileSize() == null ? 0L : f.getFileSize()).sum();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("fileCount", fileCount);
        map.put("totalSize", totalSize);
        map.put("folderCount", folderCount);
        map.put("legacyCount", legacyCount);
        return map;
    }

    @Override
    public Map<String, Object> importLegacy(List<ResourceFolder> folders, List<ResourceFile> files) {
        // 1) 先导入文件夹(两遍法建立 oldId→newId)
        Map<String, Object> folderResult = resourceFolderService.importFolders(folders);
        @SuppressWarnings("unchecked")
        Map<Long, Long> folderMap = (Map<Long, Long>) folderResult.get("oldToNew");

        // 2) 再导入文件, oldParentId 映射到新 folderId
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (files == null) {
            files = new ArrayList<>();
        }
        for (int i = 0; i < files.size(); i++) {
            ResourceFile f = files.get(i);
            try {
                Long oldId = f.getOldId();
                ResourceFile exist = oldId == null ? null : resourceFileMapper.selectOne(
                        new LambdaQueryWrapper<ResourceFile>().eq(ResourceFile::getOldId, oldId).last("limit 1"));
                Long newFolderId = null;
                // folderMap 的 key 为 Long, f.oldParentId 为 Integer, 需 longValue 统一类型
                if (f.getOldParentId() != null && folderMap != null) {
                    newFolderId = folderMap.get(f.getOldParentId().longValue());
                }
                if (exist == null) {
                    f.setId(null);
                    f.setFolderId(newFolderId);
                    if (!StringUtils.hasText(f.getStorageType())) {
                        f.setStorageType("legacy");
                    }
                    if (f.getLegacyEnabled() == null) {
                        f.setLegacyEnabled(1);
                    }
                    resourceFileMapper.insert(f);
                    created++;
                } else {
                    f.setId(exist.getId());
                    f.setFolderId(newFolderId);
                    resourceFileMapper.updateById(f);
                    updated++;
                }
            } catch (Exception e) {
                failed++;
                errors.add("文件第" + (i + 1) + "条: " + e.getMessage());
                log.warn("[资源文件迁移] 第{}条失败: {}", i + 1, e.getMessage());
            }
        }

        Map<String, Object> fileResult = new LinkedHashMap<>();
        fileResult.put("total", files.size());
        fileResult.put("created", created);
        fileResult.put("updated", updated);
        fileResult.put("failed", failed);
        fileResult.put("errors", errors);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("folders", folderResult);
        result.put("files", fileResult);
        return result;
    }

    private String currentLogin() {
        try {
            return StpUtil.getLoginIdAsString();
        } catch (Exception ignore) {
            return null;
        }
    }
}
