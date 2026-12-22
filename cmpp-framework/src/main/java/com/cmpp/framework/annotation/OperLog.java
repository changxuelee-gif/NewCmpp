package com.cmpp.framework.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志注解
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 标注在 Controller 方法上, 由 {@code OperLogAspect} 环绕拦截并异步/同步落库到 sys_oper_log。
 * 示例: {@code @OperLog(title = "用户管理", businessType = OperLogType.INSERT)}
 * </p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OperLog {

    /** 模块标题, 如 "用户管理" */
    String title();

    /** 业务类型, 默认其他 */
    OperLogType businessType() default OperLogType.OTHER;
}
