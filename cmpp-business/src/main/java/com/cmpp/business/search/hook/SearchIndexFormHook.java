package com.cmpp.business.search.hook;

import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.hook.FormDataHook;
import com.cmpp.business.search.service.SearchIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 表单数据搜索索引钩子(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 忠实旧系统"表单保存后推送 Solr"(SearchPlugin.putData)的时机:
 * 表单数据提交落库后增量 upsert 到对应 FORM 索引, 删除后从索引移除。
 * 仅当该表单已建搜索索引时才动作; 索引异常不影响表单主流程(FormHookDispatcher 已做异常隔离,
 * 这里再兜底 try-catch)。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexFormHook implements FormDataHook {

    private final SearchIndexService searchIndexService;

    @Override
    public void afterSubmit(FormDef form, FormData data) {
        try {
            searchIndexService.onFormSubmitted(form, data);
        } catch (Exception e) {
            log.warn("[搜索索引钩子] afterSubmit 失败 formId={} dataId={}: {}",
                    form == null ? null : form.getId(), data == null ? null : data.getId(), e.getMessage());
        }
    }

    @Override
    public void afterDelete(FormDef form, FormData data) {
        try {
            searchIndexService.onFormDeleted(form, data);
        } catch (Exception e) {
            log.warn("[搜索索引钩子] afterDelete 失败 formId={} dataId={}: {}",
                    form == null ? null : form.getId(), data == null ? null : data.getId(), e.getMessage());
        }
    }
}
