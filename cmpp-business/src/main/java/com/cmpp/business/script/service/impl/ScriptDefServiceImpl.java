package com.cmpp.business.script.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.script.dto.ScriptDefSaveDTO;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.entity.ScriptVersion;
import com.cmpp.business.script.mapper.ScriptDefMapper;
import com.cmpp.business.script.mapper.ScriptVersionMapper;
import com.cmpp.business.script.service.ScriptDefService;
import com.cmpp.common.result.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本定义服务实现(阶段7)。
 * <p>开发者: licx 2026-12。版本策略: 新增脚本若有源码生成 v1; 更新时仅当源码 MD5 变化才追加版本,
 * 回滚不覆盖历史而是新增一个指向旧内容的新版本(可追溯)。</p>
 *
 * @author licx
 */
@Service
public class ScriptDefServiceImpl implements ScriptDefService {

    private final ScriptDefMapper scriptDefMapper;
    private final ScriptVersionMapper scriptVersionMapper;

    public ScriptDefServiceImpl(ScriptDefMapper scriptDefMapper, ScriptVersionMapper scriptVersionMapper) {
        this.scriptDefMapper = scriptDefMapper;
        this.scriptVersionMapper = scriptVersionMapper;
    }

    @Override
    public PageResult<ScriptDef> page(long pageNum, long pageSize, String keyword, String scriptType, Integer status, String source) {
        LambdaQueryWrapper<ScriptDef> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(ScriptDef::getScriptCode, keyword)
                    .or().like(ScriptDef::getScriptName, keyword)
                    .or().like(ScriptDef::getDescription, keyword));
        }
        if (scriptType != null && !scriptType.isBlank()) {
            w.eq(ScriptDef::getScriptType, scriptType);
        }
        if (status != null) {
            w.eq(ScriptDef::getStatus, status);
        }
        if (source != null && !source.isBlank()) {
            w.eq(ScriptDef::getSource, source);
        }
        w.orderByDesc(ScriptDef::getUpdateTime).orderByDesc(ScriptDef::getId);
        Page<ScriptDef> page = scriptDefMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return PageResult.of(page);
    }

    @Override
    public ScriptDef detail(Long id) {
        ScriptDef def = scriptDefMapper.selectById(id);
        if (def == null) {
            throw new IllegalArgumentException("脚本不存在: " + id);
        }
        return def;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long save(ScriptDefSaveDTO dto, Long operatorId) {
        if (dto.getScriptCode() == null || dto.getScriptCode().isBlank()) {
            throw new IllegalArgumentException("脚本编码不能为空");
        }
        if (dto.getScriptName() == null || dto.getScriptName().isBlank()) {
            throw new IllegalArgumentException("脚本名称不能为空");
        }
        String code = dto.getScriptCode().trim();
        String content = dto.getContent() == null ? "" : dto.getContent();
        String md5 = md5(content);

        if (dto.getId() == null) {
            // 新增: 编码唯一校验
            Long exists = scriptDefMapper.selectCount(new LambdaQueryWrapper<ScriptDef>()
                    .eq(ScriptDef::getScriptCode, code));
            if (exists != null && exists > 0) {
                throw new IllegalArgumentException("脚本编码已存在: " + code);
            }
            ScriptDef def = new ScriptDef();
            def.setScriptCode(code);
            def.setScriptName(dto.getScriptName().trim());
            def.setScriptType(dto.getScriptType() == null || dto.getScriptType().isBlank() ? "other" : dto.getScriptType());
            def.setCategory(dto.getCategory());
            def.setDescription(dto.getDescription());
            def.setContent(content);
            def.setStatus(dto.getStatus() == null ? 0 : dto.getStatus());
            def.setCurrentVersion(0);
            def.setSource("manual");
            def.setCreateBy(operatorId);
            def.setUpdateBy(operatorId);
            def.setCreateTime(LocalDateTime.now());
            def.setUpdateTime(LocalDateTime.now());
            scriptDefMapper.insert(def);

            if (!content.isEmpty()) {
                appendVersion(def, 1, content, md5, dto.getChangeNote(), operatorId);
                def.setCurrentVersion(1);
                scriptDefMapper.updateById(def);
            }
            return def.getId();
        }

        // 更新
        ScriptDef def = detail(dto.getId());
        def.setScriptName(dto.getScriptName().trim());
        if (dto.getScriptType() != null && !dto.getScriptType().isBlank()) {
            def.setScriptType(dto.getScriptType());
        }
        def.setCategory(dto.getCategory());
        def.setDescription(dto.getDescription());
        if (dto.getStatus() != null) {
            def.setStatus(dto.getStatus());
        }
        def.setUpdateBy(operatorId);
        def.setUpdateTime(LocalDateTime.now());

        // 源码变化才追加版本
        boolean contentChanged = !md5.equals(md5(def.getContent() == null ? "" : def.getContent()));
        if (contentChanged) {
            def.setContent(content);
            int nextVersion = (def.getCurrentVersion() == null ? 0 : def.getCurrentVersion()) + 1;
            appendVersion(def, nextVersion, content, md5, dto.getChangeNote(), operatorId);
            def.setCurrentVersion(nextVersion);
        }
        scriptDefMapper.updateById(def);
        return def.getId();
    }

    @Override
    public void remove(Long id) {
        scriptDefMapper.deleteById(id);
    }

    @Override
    public List<ScriptVersion> versions(Long scriptId) {
        return scriptVersionMapper.selectList(new LambdaQueryWrapper<ScriptVersion>()
                .eq(ScriptVersion::getScriptId, scriptId)
                .orderByDesc(ScriptVersion::getVersionNo));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rollback(Long scriptId, Integer versionNo, String changeNote, Long operatorId) {
        ScriptDef def = detail(scriptId);
        ScriptVersion target = scriptVersionMapper.selectOne(new LambdaQueryWrapper<ScriptVersion>()
                .eq(ScriptVersion::getScriptId, scriptId)
                .eq(ScriptVersion::getVersionNo, versionNo));
        if (target == null) {
            throw new IllegalArgumentException("版本不存在: scriptId=" + scriptId + ", version=" + versionNo);
        }
        int nextVersion = (def.getCurrentVersion() == null ? 0 : def.getCurrentVersion()) + 1;
        String note = changeNote == null || changeNote.isBlank()
                ? "回滚到 v" + versionNo : changeNote;
        appendVersion(def, nextVersion, target.getContent(), md5(target.getContent() == null ? "" : target.getContent()), note, operatorId);
        def.setContent(target.getContent());
        def.setCurrentVersion(nextVersion);
        def.setUpdateBy(operatorId);
        def.setUpdateTime(LocalDateTime.now());
        scriptDefMapper.updateById(def);
    }

    @Override
    public void toggleStatus(Long id, Integer status) {
        ScriptDef def = detail(id);
        def.setStatus(status);
        def.setUpdateTime(LocalDateTime.now());
        scriptDefMapper.updateById(def);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLegacyScripts(List<Map<String, Object>> items) {
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> row : items) {
                try {
                    Integer legacyId = toInt(row.get("id"));
                    String name = str(row.get("name"));
                    if (legacyId == null || name == null || name.isBlank()) {
                        failed++;
                        errors.add("缺少 id/name: " + row);
                        continue;
                    }
                    // 含逻辑删除行查询: 唯一索引 uk_scr_legacy_id 不区分 deleted, 重导需恢复已删残留
                    ScriptDef existing = scriptDefMapper.selectByLegacyIdIncludeDeleted(legacyId);
                    if (existing == null) {
                        // 编码唯一兜底: 若旧 name 与手工脚本冲突, 加 legacy 前缀
                        String code = name;
                        Long codeCount = scriptDefMapper.selectCount(new LambdaQueryWrapper<ScriptDef>()
                                .eq(ScriptDef::getScriptCode, code));
                        if (codeCount != null && codeCount > 0) {
                            code = "legacy_" + legacyId + "_" + name;
                        }
                        ScriptDef def = new ScriptDef();
                        def.setScriptCode(code);
                        def.setScriptName(name);
                        def.setScriptType("common");
                        def.setDescription(str(row.get("intro")));
                        def.setContent(null);
                        def.setStatus(0);
                        def.setCurrentVersion(0);
                        def.setSource("legacy");
                        def.setLegacyId(legacyId);
                        def.setNodeId(toInt(row.get("nodeid")));
                        def.setCreator(str(row.get("creator")));
                        def.setCreateTime(epochSecond(row.get("createdate")));
                        def.setUpdateTime(LocalDateTime.now());
                        scriptDefMapper.insert(def);
                        created++;
                    } else {
                        if (existing.getDeleted() != null && existing.getDeleted() == 1) {
                            scriptDefMapper.restoreById(existing.getId());
                            existing.setDeleted(0);
                        }
                        existing.setScriptName(name);
                        existing.setDescription(str(row.get("intro")));
                        existing.setNodeId(toInt(row.get("nodeid")));
                        existing.setCreator(str(row.get("creator")));
                        existing.setUpdateTime(LocalDateTime.now());
                        scriptDefMapper.updateById(existing);
                        updated++;
                    }
                } catch (Exception e) {
                    failed++;
                    errors.add(e.getMessage());
                }
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("total", items == null ? 0 : items.size());
        result.put("created", created);
        result.put("updated", updated);
        result.put("failed", failed);
        result.put("errors", errors);
        return result;
    }

    private void appendVersion(ScriptDef def, int versionNo, String content, String md5, String note, Long operatorId) {
        ScriptVersion v = new ScriptVersion();
        v.setScriptId(def.getId());
        v.setVersionNo(versionNo);
        v.setContent(content);
        v.setMd5(md5);
        v.setChangeNote(note);
        v.setCreateBy(operatorId);
        v.setCreateTime(LocalDateTime.now());
        scriptVersionMapper.insert(v);
    }

    private String md5(String text) {
        return DigestUtils.md5DigestAsHex(text.getBytes(StandardCharsets.UTF_8));
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private Integer toInt(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private LocalDateTime epochSecond(Object o) {
        Integer sec = toInt(o);
        if (sec == null || sec <= 0) {
            return null;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(sec), ZoneId.systemDefault());
    }
}
