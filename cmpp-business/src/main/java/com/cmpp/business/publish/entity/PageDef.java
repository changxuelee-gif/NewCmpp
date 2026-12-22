package com.cmpp.business.publish.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 动态发布页面定义(阶段8)。
 * <p>开发者: licx 2026-12 全新重构。合并旧库两张页面表:
 * <ul>
 *   <li>cmpp_dynamicpage(v1, 1197 行): id/name/url/nodeId/description/params/author/updater;</li>
 *   <li>cmpp_dynamic2page(v2, 114 行): 额外 domain/dataExpression/status/cache_timeout/statisticsUrl。</li>
 * </ul>
 * 旧架构由后台推送到独立 dynetty 前端服务器; 新系统在单体内由 PublishRenderService 直接渲染。</p>
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("page_def")
public class PageDef extends BaseEntity {

    /** 频道节点 ID(旧 nodeId) */
    private Long nodeId;
    /** 页面业务编码(唯一), 前台入口 /p/{pageCode} */
    private String pageCode;
    /** 页面名称 */
    private String pageName;
    /** 前台访问路径(兼容旧 url, 如 /fm/read/...html) */
    private String pageUrl;
    /** 绑定域名(v2 domain) */
    private String domain;
    /** 页面描述 */
    private String description;
    /** 参数定义 JSON 数组 [{name,type,desc}] */
    private String paramsJson;
    /** 数据表达式(v2 dataExpression, 保留兼容) */
    private String dataExpression;
    /** 绑定模板 template_def.id */
    private Long templateId;
    /** 数据池脚本 scr_script_def.id(旧 dynPage 类型) */
    private Long dataScriptId;
    /** 页面缓存秒数(旧 v2 cache_timeout), 0 不缓存 */
    private Integer cacheSeconds;
    /** 状态: 0 草稿 1 已发布 2 已下线 */
    private Integer status;
    /** 统计上报地址(v2 statisticsUrl) */
    private String statisticsUrl;
    /** 来源: manual / legacy_v1 / legacy_v2 */
    private String source;
    /** 旧表主键(迁移幂等键) */
    private String legacyId;
    /** 页面定义版本号 */
    private Integer version;
    /** 最近发布时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime publishTime;
}
