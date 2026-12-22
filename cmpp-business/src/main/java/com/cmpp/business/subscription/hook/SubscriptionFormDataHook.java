package com.cmpp.business.subscription.hook;

import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.hook.FormDataHook;
import com.cmpp.business.subscription.service.SubPushService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 表单提交 -> 数据订阅自动推送钩子(阶段 9b-4)。
 * <p>挂载到阶段5 预留的 {@link FormDataHook#afterSubmit} 扩展点, 数据落库成功后异步触发订阅推送,
 * 与旧 FormService/FormHelper 在表单保存后调用 SubscribeService.process 完全对齐。
 * 钩子内部异常仅告警, 不影响表单提交主流程(FormHookDispatcher 亦有异常隔离)。</p>
 *
 * @author licx 2026-12 全新重构
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SubscriptionFormDataHook implements FormDataHook {

    private final SubPushService subPushService;
    private final ObjectMapper objectMapper;

    @Override
    public void afterSubmit(FormDef form, FormData data) {
        try {
            Map<String, Object> record = new HashMap<>();
            if (data.getDataJson() != null && !data.getDataJson().isBlank()) {
                record = objectMapper.readValue(data.getDataJson(),
                        new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                        });
            }
            record.putIfAbsent("id", data.getId());
            // 异步触发, 不阻塞提交响应
            subPushService.triggerByForm(form.getId(), form.getNodeId(), data.getId(), record);
        } catch (Exception e) {
            log.warn("订阅推送钩子解析表单数据失败 formId={} dataId={}: {}",
                    form.getId(), data.getId(), e.getMessage());
        }
    }
}
