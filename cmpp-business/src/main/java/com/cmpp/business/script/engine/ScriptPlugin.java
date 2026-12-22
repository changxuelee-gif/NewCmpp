package com.cmpp.business.script.engine;

/**
 * 脚本内置插件统一接口(阶段7)。
 * <p>开发者: licx 2026-12。旧 cmpp_script 的插件继承抽象 ScriptPlugin 并由 ScriptPluginFactory 反射注册;
 * 新引擎改为 Spring Bean + 本接口, 启动时由 {@code ScriptPluginRegistry} 收集并反射生成方法文档,
 * 执行时把插件实例注入 Rhino Scope 作为全局变量(JS 中以插件编码调用, 如 {@code log.info('x')})。</p>
 *
 * @author licx
 */
public interface ScriptPlugin {

    /** 插件编码(JS 全局变量名), 如 log / string / util / json / date / db */
    String code();

    /** 插件中文名 */
    String name();

    /** 分类(对齐旧 @PluginClass.tag), 如 日志/字符串/工具/数据 */
    String category();

    /** 适用范围(逗号分隔, 对齐旧 scope) */
    String scope();

    /** 插件说明 */
    String description();
}
