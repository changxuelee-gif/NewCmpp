package com.cmpp.business.script.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 插件定义/归档实体(阶段7)。对应 scr_plugin_def。
 * <p>两类记录共用一张表:
 * <ul>
 *   <li>builtin=1: 新引擎内置 Java 插件(log/string/util/json/date/db), methods_json 为反射文档;</li>
 *   <li>builtin=0: 旧 cmpp_wf_plugin_def 155 条工作流节点插件配置归档(plugin_code=wfplugin_&lt;legacyId&gt;)。</li>
 * </ul></p>
 *
 * @author licx
 */
@Data
@TableName("scr_plugin_def")
public class PluginDef {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 插件编码(JS 全局名; 旧归档为 wfplugin_<legacyId>) */
    private String pluginCode;

    private String pluginName;

    /** 分类 */
    private String category;

    /** 适用范围(逗号分隔) */
    private String scope;

    private String description;

    /** 方法文档 JSON */
    private String methodsJson;

    /** 1 内置 / 0 旧归档 */
    private Integer builtin;

    private Integer enabled;

    // ===== 旧 cmpp_wf_plugin_def 归档字段 =====
    private Integer legacyId;
    /** 0 动作 / 2 条件 */
    private Integer pluginType;
    private Integer nodeId;
    private Integer activityId;
    private String mailTo;
    private String rtxTo;
    private String smsTo;
    private String scriptType;
    private String stopOnException;
    private String executeCase;
    private String cfgCode;
    private String rawJson;
    private LocalDateTime importTime;

    private Long createBy;
    private Long updateBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableLogic(value = "0", delval = "1")
    private Integer deleted;
}
