package com.cmpp.business.runtimecompat.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * DataProvider 通用数据查询审计(阶段14b, 只追加)。
 *
 * @author licx
 */
@Data
@TableName("data_provider_call_log")
public class DataProviderCallLog {

    private Long id;
    private Long nodeId;
    private Long formId;
    private String fromSource;
    private String fields;
    private String whereClause;
    private String q;
    private Integer startOffset;
    private Integer limitSize;
    private Long totalCount;
    private Long costMs;
    private String clientIp;
    /** 0 失败 1 成功 */
    private Integer success;
    private String errorMsg;
    private LocalDateTime createTime;
}
