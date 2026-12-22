package com.cmpp.business.resource.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.cmpp.business.resource.entity.ResourceFile;
import com.cmpp.business.resource.entity.ResourceFolder;
import com.cmpp.business.resource.service.ResourceFolderService;
import com.cmpp.business.resource.service.ResourceService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 资源库接口(阶段9b-2 增强)
 * <p>
 * 文件: 上传/分页/详情/更新元数据/删除/在线文本编辑/旧库导入;
 * 文件夹: 列表/新建/重命名/移动/递归删除。
 * 开发者: licx 2026-12 全新重构。
 */
@Tag(name = "资源库")
@RestController
@RequestMapping("/api/v1/resources")
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceService resourceService;
    private final ResourceFolderService folderService;
    private final ObjectMapper objectMapper;

    @Operation(summary = "上传文件(multipart/form-data, 支持 MD5 秒传)")
    @PostMapping("/upload")
    @SaCheckPermission("resource:file:upload")
    public Result<ResourceFile> upload(@RequestParam("file") MultipartFile file,
                                       @RequestParam(required = false) Long nodeId,
                                       @RequestParam(required = false) Long folderId) {
        return Result.ok(resourceService.store(file, nodeId, folderId));
    }

    @Operation(summary = "分页查询资源")
    @GetMapping("/page")
    @SaCheckPermission("resource:file:list")
    public Result<PageResult<ResourceFile>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "10") long pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) Long folderId,
                                                 @RequestParam(required = false) Long nodeId,
                                                 @RequestParam(required = false) String fileType,
                                                 @RequestParam(required = false) String source) {
        return Result.ok(resourceService.page(pageNum, pageSize, keyword, folderId, nodeId, fileType, source));
    }

    @Operation(summary = "资源库概览统计")
    @GetMapping("/stats")
    @SaCheckPermission("resource:file:list")
    public Result<Map<String, Object>> stats() {
        return Result.ok(resourceService.stats());
    }

    @Operation(summary = "资源详情")
    @GetMapping("/{id}")
    @SaCheckPermission("resource:file:list")
    public Result<ResourceFile> detail(@PathVariable Long id) {
        return Result.ok(resourceService.getById(id));
    }

    @Operation(summary = "更新资源元数据(重命名/描述/移动文件夹)")
    @PutMapping("/{id}")
    @SaCheckPermission("resource:file:edit")
    public Result<ResourceFile> update(@PathVariable Long id, @RequestBody ResourceFile body) {
        return Result.ok(resourceService.updateMeta(id, body.getOriginalName(), body.getFileDesc(), body.getFolderId()));
    }

    @Operation(summary = "删除资源(逻辑删除)")
    @DeleteMapping("/{id}")
    @SaCheckPermission("resource:file:remove")
    public Result<Void> delete(@PathVariable Long id) {
        resourceService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "读取文本资源内容(在线编辑)")
    @GetMapping("/{id}/content")
    @SaCheckPermission("resource:file:edit")
    public Result<String> content(@PathVariable Long id) {
        return Result.ok(resourceService.readContent(id));
    }

    @Operation(summary = "保存文本资源内容")
    @PutMapping("/{id}/content")
    @SaCheckPermission("resource:file:edit")
    public Result<Void> saveContent(@PathVariable Long id, @RequestBody Map<String, String> body) {
        resourceService.writeContent(id, body == null ? null : body.get("content"));
        return Result.ok();
    }

    // ==================== 文件夹 ====================

    @Operation(summary = "文件夹平铺列表(前端组树)")
    @GetMapping("/folder/list")
    @SaCheckPermission("resource:file:list")
    public Result<List<ResourceFolder>> folderList(@RequestParam(required = false) Long nodeId) {
        return Result.ok(folderService.list(nodeId));
    }

    @Operation(summary = "新建文件夹")
    @PostMapping("/folder")
    @SaCheckPermission("resource:folder:add")
    public Result<ResourceFolder> folderCreate(@RequestBody ResourceFolder folder) {
        return Result.ok(folderService.create(folder));
    }

    @Operation(summary = "重命名/移动文件夹")
    @PutMapping("/folder/{id}")
    @SaCheckPermission("resource:folder:edit")
    public Result<Void> folderUpdate(@PathVariable Long id, @RequestBody ResourceFolder body) {
        if (body.getParentId() != null) {
            folderService.move(id, body.getParentId());
        }
        if (StringUtils.hasText(body.getFolderName())) {
            folderService.rename(id, body.getFolderName());
        }
        return Result.ok();
    }

    @Operation(summary = "递归删除文件夹(含子文件夹与文件)")
    @DeleteMapping("/folder/{id}")
    @SaCheckPermission("resource:folder:remove")
    public Result<Void> folderDelete(@PathVariable Long id) {
        folderService.remove(id);
        return Result.ok();
    }

    // ==================== 旧库迁移 ====================

    @Operation(summary = "旧 cmpp_resource_folder/file 幂等导入")
    @PostMapping("/import")
    @SaCheckPermission("resource:file:import")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        List<ResourceFolder> folders = objectMapper.convertValue(
                body == null ? null : body.get("folders"), new TypeReference<List<ResourceFolder>>() {
                });
        List<ResourceFile> files = objectMapper.convertValue(
                body == null ? null : body.get("files"), new TypeReference<List<ResourceFile>>() {
                });
        return Result.ok(resourceService.importLegacy(folders, files));
    }
}
