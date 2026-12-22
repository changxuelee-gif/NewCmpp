package com.cmpp.business.form.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 表单字段级校验错误
 * <p>
 * 开发者: licx 2026-12 全新重构(阶段2 表单设计器/动态填报)
 * 由 {@code FormDataValidator} 产出, 随业务异常 data 字段返回前端, 用于表单项内联标红。
 *
 * @author licx
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FormFieldError {

    /** 字段 key(对应 configJson.fields[].field) */
    private String field;

    /** 字段中文名(便于直接展示) */
    private String label;

    /** 错误提示 */
    private String message;
}
