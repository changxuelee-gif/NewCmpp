package com.cmpp.business.publish.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.publish.engine.PublishRenderService;
import com.cmpp.business.publish.entity.TemplateDef;
import com.cmpp.business.publish.entity.TemplateVersion;
import com.cmpp.business.publish.mapper.TemplateDefMapper;
import com.cmpp.business.publish.mapper.TemplateVersionMapper;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 模板版本服务(阶段8)。
 * <p>开发者: licx 2026-12。模板每次保存生成版本快照; 回滚=取历史版本内容覆盖当前模板并再生成一条新版本
 * (与阶段7 脚本回滚策略一致, 保证版本链只增不改、可追溯)。</p>
 *
 * @author licx
 */
@Service
public class TemplateVersionService {

    private final TemplateVersionMapper versionMapper;
    private final TemplateDefMapper templateMapper;
    private final PublishRenderService renderService;

    public TemplateVersionService(TemplateVersionMapper versionMapper, TemplateDefMapper templateMapper,
                                  PublishRenderService renderService) {
        this.versionMapper = versionMapper;
        this.templateMapper = templateMapper;
        this.renderService = renderService;
    }

    /** 保存模板时生成快照(版本号递增) */
    public void snapshot(TemplateDef tpl, String changeNote) {
        if (tpl == null || tpl.getId() == null) {
            return;
        }
        Integer maxNo = versionMapper.selectList(new LambdaQueryWrapper<TemplateVersion>()
                        .eq(TemplateVersion::getTemplateId, tpl.getId())
                        .orderByDesc(TemplateVersion::getVersionNo).last("limit 1"))
                .stream().findFirst().map(TemplateVersion::getVersionNo).orElse(0);
        TemplateVersion v = new TemplateVersion();
        v.setTemplateId(tpl.getId());
        v.setVersionNo(maxNo + 1);
        v.setTemplateCode(tpl.getTemplateCode());
        v.setTemplateName(tpl.getTemplateName());
        v.setContent(tpl.getContent());
        v.setChangeNote(changeNote);
        v.setCreateBy(currentUserId());
        v.setCreateTime(LocalDateTime.now());
        versionMapper.insert(v);
    }

    /** 版本列表(新→旧) */
    public List<TemplateVersion> versions(Long templateId) {
        return versionMapper.selectList(new LambdaQueryWrapper<TemplateVersion>()
                .eq(TemplateVersion::getTemplateId, templateId)
                .orderByDesc(TemplateVersion::getVersionNo));
    }

    /**
     * 回滚到指定版本: 用历史内容覆盖模板, 并生成一条新版本快照。
     * @return 新生成的版本号
     */
    public int rollback(Long templateId, Integer versionNo, String changeNote) {
        TemplateDef tpl = templateMapper.selectById(templateId);
        if (tpl == null) {
            throw new IllegalArgumentException("模板不存在: " + templateId);
        }
        TemplateVersion target = versionMapper.selectOne(new LambdaQueryWrapper<TemplateVersion>()
                .eq(TemplateVersion::getTemplateId, templateId)
                .eq(TemplateVersion::getVersionNo, versionNo).last("limit 1"));
        if (target == null) {
            throw new IllegalArgumentException("目标版本不存在: " + versionNo);
        }
        tpl.setContent(target.getContent());
        templateMapper.updateById(tpl);
        snapshot(tpl, "回滚到 v" + versionNo + (changeNote == null || changeNote.isBlank() ? "" : "：" + changeNote));
        return versions(templateId).get(0).getVersionNo();
    }

    /** 后台模板预览: 渲染任意模板字符串 */
    public String preview(String templateContent, Map<String, Object> data) throws Exception {
        return renderService.previewTemplate(templateContent, data);
    }

    private Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }
}
