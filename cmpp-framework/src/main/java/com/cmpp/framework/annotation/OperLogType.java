package com.cmpp.framework.annotation;

/**
 * 操作日志业务类型
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public enum OperLogType {

    /** 其他 */
    OTHER,
    /** 新增 */
    INSERT,
    /** 修改 */
    UPDATE,
    /** 删除 */
    DELETE,
    /** 导出 */
    EXPORT,
    /** 登录 */
    LOGIN,
    /** 查询 */
    QUERY
}
