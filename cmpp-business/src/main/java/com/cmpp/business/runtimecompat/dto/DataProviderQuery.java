package com.cmpp.business.runtimecompat.dto;

import lombok.Data;

/**
 * DataProvider 兼容查询参数(阶段14b)。
 * <p>字段名与旧 DataProviderAction 完全对齐: nodeId/formId/listId/dataId/from/fields/where/q/
 * sorts/start/limit/callback/ext, 便于旧调用方零改造迁移。nodeId/formId/dataId 用 String 接收,
 * 以兼容旧业务编码(19001)与雪花 ID, 服务层统一解析。</p>
 *
 * @author licx
 */
@Data
public class DataProviderQuery {

    /** 节点(旧 nodeId, 兼容 node_code/old_id/雪花) */
    private String nodeId;

    /** 表单(旧 formId, 兼容 form_def.id / form_code / table_name=frm_xxx) */
    private String formId;

    /** 可选列表配置 ID(旧 listId, 预留) */
    private String listId;

    /** getDataById 使用的数据主键(兼容 form_data.id / biz_key) */
    private String dataId;

    /** 来源: db(直查表单数据) / service(搜索服务, 新系统统一映射 form_data) */
    private String from = "service";

    /** 返回字段, 逗号分隔; * 或空=全部 */
    private String fields = "*";

    /** 旧裸 where 片段, 如 id>5 and status=1(新系统安全解析为参数化条件) */
    private String where;

    /** 关键字(旧 q) */
    private String q;

    /** 排序, 裸片段 id desc,title asc 或 JSON 数组 */
    private String sorts;

    /** 起始偏移 */
    private Integer start = 0;

    /** 每页条数 */
    private Integer limit = 0;

    /** JSONP 回调名(旧 callback) */
    private String callback;

    /** JSONP 第二参数原文(旧 ext, 如 32,'dd') */
    private String ext;
}
