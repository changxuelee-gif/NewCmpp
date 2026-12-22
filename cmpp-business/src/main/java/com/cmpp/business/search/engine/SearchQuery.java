package com.cmpp.business.search.engine;

import lombok.Data;

import java.util.List;

/**
 * 搜索查询参数(阶段 9b-5a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 对齐旧 {@code SearchPlugin.getData(nodeId,formId,wheres,fields,sorts,start,limit)} 的入参语义:
 * 节点/表单定位索引、关键词、返回字段、排序、分页。indexId 由 Service 按 node+form/bizType 定位后回填。
 * </p>
 */
@Data
public class SearchQuery {

    /** 索引台账 ID(Service 定位后回填; 引擎层必填) */
    private Long indexId;

    /** 节点 ID */
    private Long nodeId;

    /** 表单定义 ID(FORM 域) */
    private Long formId;

    /** 业务域 FORM/CONTENT */
    private String bizType;

    /** 关键词(支持旧简单搜索约定: 空格=AND, #=OR, 前缀-=NOT) */
    private String keyword;

    /** 需要返回的字段(旧 returnFiled; 本地引擎从 fields_json 提取) */
    private List<String> fields;

    /** 排序字段(白名单: id/createTime/title) */
    private String sortField;

    /** 排序方向 asc/desc, 默认 desc */
    private String sortOrder;

    /** 页码(从 1 开始) */
    private long pageNum = 1;

    /** 每页条数(旧 limit, 上限 1000 对齐 resetLimit) */
    private long pageSize = 10;
}
