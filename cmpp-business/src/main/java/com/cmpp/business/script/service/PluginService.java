package com.cmpp.business.script.service;

import com.cmpp.business.script.entity.PluginDef;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 插件中心服务(阶段7): 内置插件文档 + 旧 cmpp_wf_plugin_def 归档迁移。
 *
 * @author licx
 */
public interface PluginService {

    /** 内置 Java 插件及反射方法文档 */
    List<Map<String, Object>> builtinDocs();

    /** 旧工作流插件配置归档分页(builtin=0) */
    PageResult<PluginDef> legacyPage(long pageNum, long pageSize, Integer pluginType, Integer nodeId, String keyword);

    /** 旧 cmpp_wf_plugin_def(155 条)幂等导入, 返回 total/created/updated/failed */
    Map<String, Object> importLegacyPlugins(List<Map<String, Object>> items);
}
