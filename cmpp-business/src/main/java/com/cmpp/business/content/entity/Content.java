package com.cmpp.business.content.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 内容(对应旧系统文章/推荐位内容, 阶段1 新表 content)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * status: 0 草稿 1 待审核 2 已发布 3 已下线; 阶段2 扩展栏目(category)、推荐位、多频道与版本快照。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("content")
public class Content extends BaseEntity {

    /** 所属频道节点 ID */
    private Long nodeId;
    /** 栏目 ID(阶段2 建 content_category) */
    private Long categoryId;
    /** 标题 */
    private String title;
    /** 副标题 */
    private String subtitle;
    /** 摘要 */
    private String summary;
    /** 封面图 URL */
    private String coverUrl;
    /** 正文 HTML */
    private String contentHtml;
    /** 作者 */
    private String author;
    /** 来源 */
    private String source;
    /** 状态: 0 草稿 1 待审 2 已发布 3 下线 */
    private Integer status;
    /** 排序号(升序) */
    private Integer sortNo;
    /** 浏览量 */
    private Long viewCount;
    /** 发布时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime publishTime;
}
