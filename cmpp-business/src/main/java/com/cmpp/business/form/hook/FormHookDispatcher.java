package com.cmpp.business.form.hook;

import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 表单钩子分发器: 收集容器中所有 {@link FormDataHook} 实现并按顺序调用。
 * <p>
 * 阶段5 暂无业务实现(空列表), 仅固化调用链与异常隔离; 阶段7 脚本引擎接入后自动生效。
 * 单个钩子抛异常不影响其他钩子与主流程(after 类钩子异常仅告警)。
 * <p>
 * 开发者: licx 2026-12 全新重构
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FormHookDispatcher {

    /** Spring 注入所有 FormDataHook Bean; 无实现时为空集合。 */
    private final List<FormDataHook> hooks;

    public void beforeSubmit(FormDef form, Map<String, Object> data) {
        for (FormDataHook hook : hooks) {
            try {
                hook.beforeSubmit(form, data);
            } catch (Exception e) {
                // before 钩子允许中断提交, 这里向上抛出由全局异常处理; 但为避免单个钩子拖垮, 记录后继续?
                // 业务约定: before 校验类钩子应快速失败, 故重新抛出。
                throw e instanceof RuntimeException re ? re : new RuntimeException(e);
            }
        }
    }

    public void afterSubmit(FormDef form, FormData data) {
        for (FormDataHook hook : hooks) {
            try {
                hook.afterSubmit(form, data);
            } catch (Exception e) {
                log.warn("表单 afterSubmit 钩子执行异常 formId={} hook={}: {}",
                        form.getId(), hook.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    public void afterDelete(FormDef form, FormData data) {
        for (FormDataHook hook : hooks) {
            try {
                hook.afterDelete(form, data);
            } catch (Exception e) {
                log.warn("表单 afterDelete 钩子执行异常 formId={} hook={}: {}",
                        form.getId(), hook.getClass().getSimpleName(), e.getMessage());
            }
        }
    }
}
