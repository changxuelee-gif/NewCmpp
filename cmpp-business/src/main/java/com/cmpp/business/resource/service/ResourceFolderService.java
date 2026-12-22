package com.cmpp.business.resource.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.resource.entity.ResourceFile;
import com.cmpp.business.resource.entity.ResourceFolder;
import com.cmpp.business.resource.mapper.ResourceFileMapper;
import com.cmpp.business.resource.mapper.ResourceFolderMapper;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 资源文件夹服务(阶段9b-2)
 * <p>
 * 对齐旧 ResourceFolderMapper / ResourceBizService 的文件夹树、递归删除、按分发路径建目录能力。
 * 新系统以 parentId(雪花) 维护树, oldId 保存旧 folderID 用于迁移幂等;
 * 递归删除时同步逻辑删除子树内文件(旧系统为 enabled=false + 远程发空文件覆盖,
 * 远程覆盖随阶段10 CDN 下线切换, 本阶段仅做库内逻辑删除)。
 * 开发者: licx 2026-12。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceFolderService {

    private final ResourceFolderMapper folderMapper;
    private final ResourceFileMapper fileMapper;

    /** 平铺列表(前端按 parentId 组树); nodeId 为空=全部节点 */
    public List<ResourceFolder> list(Long nodeId) {
        LambdaQueryWrapper<ResourceFolder> qw = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            qw.eq(ResourceFolder::getNodeId, nodeId);
        }
        qw.orderByAsc(ResourceFolder::getParentId).orderByDesc(ResourceFolder::getCreateTime);
        return folderMapper.selectList(qw);
    }

    /** 按主键查文件夹(阶段18a 运行时节点归属校验用); 不存在抛 FILE_NOT_FOUND */
    public ResourceFolder getById(Long id) {
        ResourceFolder folder = folderMapper.selectById(id);
        if (folder == null) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND, "文件夹不存在");
        }
        return folder;
    }

    /** 文件夹总数(统计卡) */
    public long count() {
        return folderMapper.selectCount(null);
    }

    public ResourceFolder create(ResourceFolder folder) {
        if (!StringUtils.hasText(folder.getFolderName())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "文件夹名称不能为空");
        }
        if (folder.getParentId() == null) {
            folder.setParentId(0L);
        }
        if (folder.getDistributionEnabled() == null) {
            folder.setDistributionEnabled(true);
        }
        if (!StringUtils.hasText(folder.getAuthor())) {
            try {
                folder.setAuthor(StpUtil.getLoginIdAsString());
            } catch (Exception ignore) {
                // 未登录上下文(迁移)留空
            }
        }
        folderMapper.insert(folder);
        return folder;
    }

    public void rename(Long id, String folderName) {
        if (!StringUtils.hasText(folderName)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "文件夹名称不能为空");
        }
        ResourceFolder folder = folderMapper.selectById(id);
        if (folder == null) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND, "文件夹不存在");
        }
        folder.setFolderName(folderName.trim());
        folderMapper.updateById(folder);
    }

    /** 移动文件夹到目标父目录; 禁止移动到自身或自己的子孙目录(防环) */
    public void move(Long id, Long targetParentId) {
        ResourceFolder folder = folderMapper.selectById(id);
        if (folder == null) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND, "文件夹不存在");
        }
        long target = targetParentId == null ? 0L : targetParentId;
        if (target == id) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "不能移动到文件夹自身");
        }
        if (target > 0) {
            ResourceFolder targetFolder = folderMapper.selectById(target);
            if (targetFolder == null) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "目标父文件夹不存在");
            }
            Set<Long> subtree = collectSubtreeIds(id);
            if (subtree.contains(target)) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "不能移动到自己的子文件夹");
            }
        }
        folder.setParentId(target);
        folderMapper.updateById(folder);
    }

    /** 递归删除文件夹: 收集整棵子树, 逻辑删子树内文件与文件夹 */
    public void remove(Long id) {
        Set<Long> subtree = collectSubtreeIds(id);
        if (subtree.isEmpty()) {
            return;
        }
        // 逻辑删除子树内文件(MP @TableLogic 自动转 update deleted=1)
        fileMapper.delete(new LambdaQueryWrapper<ResourceFile>()
                .in(ResourceFile::getFolderId, subtree));
        // 逻辑删除文件夹
        folderMapper.delete(new LambdaQueryWrapper<ResourceFolder>()
                .in(ResourceFolder::getId, subtree));
        log.info("[资源库] 递归删除文件夹 id={}, 子树节点数={}", id, subtree.size());
    }

    /** 收集文件夹自身及所有子孙 id(BFS) */
    private Set<Long> collectSubtreeIds(Long rootId) {
        Set<Long> ids = new HashSet<>();
        ids.add(rootId);
        List<Long> frontier = new ArrayList<>();
        frontier.add(rootId);
        while (!frontier.isEmpty()) {
            List<ResourceFolder> children = folderMapper.selectList(new LambdaQueryWrapper<ResourceFolder>()
                    .in(ResourceFolder::getParentId, frontier));
            List<Long> next = new ArrayList<>();
            for (ResourceFolder c : children) {
                if (ids.add(c.getId())) {
                    next.add(c.getId());
                }
            }
            frontier = next;
        }
        return ids;
    }

    /**
     * 旧 cmpp_resource_folder 幂等导入(两遍法):
     * 第一遍按 oldId upsert 并建立 oldId→新id 映射(parent 先占位 0);
     * 第二遍按 oldParentId 映射修正 parentId, 保证父先于子/乱序均可正确挂树。
     * 返回 total/created/updated/failed/errors/oldToNew。
     */
    public Map<String, Object> importFolders(List<ResourceFolder> items) {
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        Map<Long, Long> oldToNew = new HashMap<>();
        if (items == null) {
            items = new ArrayList<>();
        }

        // 第一遍: upsert + 映射
        for (int i = 0; i < items.size(); i++) {
            ResourceFolder it = items.get(i);
            try {
                Long oldId = it.getOldId();
                ResourceFolder exist = oldId == null ? null : folderMapper.selectOne(
                        new LambdaQueryWrapper<ResourceFolder>().eq(ResourceFolder::getOldId, oldId).last("limit 1"));
                if (exist == null) {
                    it.setId(null);
                    it.setParentId(0L);
                    if (it.getDistributionEnabled() == null) {
                        it.setDistributionEnabled(true);
                    }
                    folderMapper.insert(it);
                    created++;
                } else {
                    it.setId(exist.getId());
                    it.setParentId(exist.getParentId() == null ? 0L : exist.getParentId());
                    folderMapper.updateById(it);
                    updated++;
                }
                if (oldId != null) {
                    oldToNew.put(oldId, it.getId());
                }
            } catch (Exception e) {
                failed++;
                errors.add("文件夹第" + (i + 1) + "条: " + e.getMessage());
                log.warn("[资源文件夹迁移] 第{}条失败: {}", i + 1, e.getMessage());
            }
        }

        // 第二遍: 修正父子关系(注意 oldToNew 的 key 为 Long, oldParentId 为 Integer, 必须 longValue 统一类型,
        // 否则 Long.equals(Integer) 恒 false 导致挂树失败 —— licx 2026-12 阶段9b-2 修复)
        for (ResourceFolder it : items) {
            if (it.getOldId() == null) {
                continue;
            }
            Long parentOldId = it.getOldParentId() == null ? null : it.getOldParentId().longValue();
            if (parentOldId != null && oldToNew.containsKey(parentOldId)) {
                Long newParent = oldToNew.get(parentOldId);
                Long selfNewId = oldToNew.get(it.getOldId());
                if (newParent != null && selfNewId != null && !newParent.equals(selfNewId)) {
                    ResourceFolder upd = new ResourceFolder();
                    upd.setId(selfNewId);
                    upd.setParentId(newParent);
                    folderMapper.updateById(upd);
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        result.put("oldToNew", oldToNew);
        return result;
    }
}
