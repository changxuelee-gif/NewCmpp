package com.cmpp.business.publish.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 前台页面访问日志(阶段8), 对应旧 cmpp_dynpagestatus(旧表 0 行, 新运行时主动落库)。
 * <p>开发者: licx 2026-12。仅追加, 不做逻辑删除/更新审计, 故不继承 BaseEntity。</p>
 *
 * @author licx
 */
@Data
@TableName("page_access_log")
public class PageAccessLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 页面 ID */
    private Long pageId;
    /** 页面编码 */
    private String pageCode;
    /** 实际访问路径 */
    private String pageUrl;
    /** 客户端 IP */
    private String clientIp;
    /** User-Agent */
    private String userAgent;
    /** 渲染耗时(毫秒) */
    private Long costMs;
    /** 是否缓存命中: 0 否 1 是 */
    private Integer cacheHit;
    /** HTTP 状态码 */
    private Integer statusCode;
    /** 访问时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime accessTime;
}
