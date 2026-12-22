package com.cmpp.business.portal.controller;

import com.cmpp.business.resource.entity.ResourceFile;
import com.cmpp.business.resource.entity.ResourceFolder;
import com.cmpp.business.resource.service.ResourceFolderService;
import com.cmpp.business.resource.service.ResourceService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.datascope.DataScopeHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 运行时资源中心接口(阶段18a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * </p>
 * <p>
 * 忠实对齐老系统运行时前台 {@code runtime/resource} 系列 FTL(list/data/customDirUpload/
 * folder/newFolder/msg)与 {@code ResourceMgrAction}(listFiles/listFolders/delete/editFileContent/
 * saveSend/fetchUndeletedFiles)的操作链: 运行时业务人员在<b>当前节点</b>下浏览/上传/新建文件夹/
 * 删除/在线编辑文本资源。
 * </p>
 * <p>
 * 安全语义与 {@link PortalRuntimeController} 完全一致:
 * <ul>
 *   <li><b>登录即可访问</b>, 不挂设计时 {@code resource:file:*}/{@code resource:folder:*} 功能权限
 *       (设计时资源库 {@link com.cmpp.business.resource.controller.ResourceController} 仍保留原权限模型);</li>
 *   <li>显式 nodeId 先经 {@link DataScopeHelper#checkNodeAccessible} 节点授权底线(普通用户越权 10003),
 *       不传 nodeId 时回退会话当前节点, 与运行时门户上下文一致;</li>
 *   <li>按 id 的写/读操作(删除、内容读写、文件夹重命名/删除)先查实体 nodeId 再做归属校验, 防止越权操作他节点资源;</li>
 *   <li>存储/文件夹/内容读写全部复用阶段9b-2 的 {@link ResourceService}/{@link ResourceFolderService},
 *       不重写存储层, 保证设计时与运行时看到同一份节点资源数据。</li>
 * </ul>
 * 与设计时接口的差异仅在"入口权限 + 节点收口", 不改变资源表结构与物理存储。
 * </p>
 */
@Tag(name = "运行时门户-资源中心(登录即可)")
@RestController
@RequestMapping("/api/v1/portal/resources")
@RequiredArgsConstructor
public class PortalResourceController {

    private final ResourceService resourceService;
    private final ResourceFolderService folderService;
    private final DataScopeHelper dataScopeHelper;

    @Operation(summary = "运行时-资源文件分页(按节点收口; 登录即可)")
    @GetMapping("/page")
    public Result<PageResult<ResourceFile>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                @RequestParam(defaultValue = "12") long pageSize,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) Long folderId,
                                                @RequestParam(required = false) Long nodeId,
                                                @RequestParam(required = false) String fileType) {
        Long effectiveNodeId = dataScopeHelper.effectiveNodeId(nodeId);
        dataScopeHelper.checkNodeAccessible(effectiveNodeId);
        // folderId=0 表示根目录(Service 内按 folder_id IS NULL/=0 处理); null 表示不限文件夹
        return Result.ok(resourceService.page(pageNum, pageSize, keyword, folderId,
                effectiveNodeId, fileType, null));
    }

    @Operation(summary = "运行时-文件夹平铺列表(前端组树; 按节点收口)")
    @GetMapping("/folder/list")
    public Result<List<ResourceFolder>> folderList(@RequestParam(required = false) Long nodeId) {
        Long effectiveNodeId = dataScopeHelper.effectiveNodeId(nodeId);
        dataScopeHelper.checkNodeAccessible(effectiveNodeId);
        return Result.ok(folderService.list(effectiveNodeId));
    }

    @Operation(summary = "运行时-上传资源到当前节点/指定文件夹(登录即可)")
    @PostMapping("/upload")
    public Result<ResourceFile> upload(@RequestParam("file") MultipartFile file,
                                        @RequestParam(required = false) Long nodeId,
                                        @RequestParam(required = false) Long folderId) {
        Long effectiveNodeId = dataScopeHelper.effectiveNodeId(nodeId);
        dataScopeHelper.checkNodeAccessible(effectiveNodeId);
        Long queryFolderId = (folderId == null || folderId <= 0L) ? null : folderId;
        return Result.ok(resourceService.store(file, effectiveNodeId, queryFolderId));
    }

    @Operation(summary = "运行时-新建文件夹(当前节点; 登录即可)")
    @PostMapping("/folder")
    public Result<ResourceFolder> folderCreate(@RequestBody ResourceFolder body) {
        Long effectiveNodeId = dataScopeHelper.effectiveNodeId(body == null ? null : body.getNodeId());
        dataScopeHelper.checkNodeAccessible(effectiveNodeId);
        if (body != null) {
            body.setNodeId(effectiveNodeId);
            if (body.getParentId() == null || body.getParentId() <= 0L) {
                body.setParentId(0L);
            }
        }
        return Result.ok(folderService.create(body));
    }

    @Operation(summary = "运行时-重命名文件夹(登录即可; 节点归属校验)")
    @PutMapping("/folder/{id}")
    public Result<Void> folderRename(@PathVariable Long id, @RequestBody Map<String, String> body) {
        ResourceFolder folder = folderService.getById(id);
        dataScopeHelper.checkNodeAccessible(folder.getNodeId());
        String name = body == null ? null : body.get("folderName");
        folderService.rename(id, name);
        return Result.ok();
    }

    @Operation(summary = "运行时-删除文件夹(递归; 登录即可; 节点归属校验)")
    @DeleteMapping("/folder/{id}")
    public Result<Void> folderDelete(@PathVariable Long id) {
        ResourceFolder folder = folderService.getById(id);
        dataScopeHelper.checkNodeAccessible(folder.getNodeId());
        folderService.remove(id);
        return Result.ok();
    }

    @Operation(summary = "运行时-删除资源文件(逻辑删除; 登录即可; 节点归属校验)")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        ResourceFile file = resourceService.getById(id);
        dataScopeHelper.checkNodeAccessible(file.getNodeId());
        resourceService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "运行时-读取文本资源内容(在线编辑; 节点归属校验)")
    @GetMapping("/{id}/content")
    public Result<String> content(@PathVariable Long id) {
        ResourceFile file = resourceService.getById(id);
        dataScopeHelper.checkNodeAccessible(file.getNodeId());
        return Result.ok(resourceService.readContent(id));
    }

    @Operation(summary = "运行时-保存文本资源内容(节点归属校验)")
    @PutMapping("/{id}/content")
    public Result<Void> saveContent(@PathVariable Long id, @RequestBody Map<String, String> body) {
        ResourceFile file = resourceService.getById(id);
        dataScopeHelper.checkNodeAccessible(file.getNodeId());
        resourceService.writeContent(id, body == null ? null : body.get("content"));
        return Result.ok();
    }
}
