package com.cmpp.business.form.hook;

import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;

import java.util.Map;

/**
 * 表单数据生命周期钩子(阶段5 预留扩展点, 阶段7 脚本引擎接入)。
 * <p>
 * 旧 CMPP 表单引擎在保存前后执行 before_save/after_save 脚本、写版本、推 Solr、写缓存;
 * 全新重构版先以 Spring Bean 扩展点固化调用时机, 默认无任何实现(空操作),
 * 阶段7 脚本引擎重建后将提供基于 Groovy/GraalJS 的 {@code ScriptFormDataHook} 实现。
 * <p>
 * 开发者: licx 2026-12 全新重构
 */
public interface FormDataHook {

    /** 提交校验通过、落库之前触发; 可修改 data(如补默认值/脱敏), 抛异常将中断提交。 */
    default void beforeSubmit(FormDef form, Map<String, Object> data) {
    }

    /** 数据落库成功之后触发; 异常仅记录日志, 不影响已提交数据。 */
    default void afterSubmit(FormDef form, FormData data) {
    }

    /** 数据删除之后触发; 异常仅记录日志。 */
    default void afterDelete(FormDef form, FormData data) {
    }
}
