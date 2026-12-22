package com.cmpp.business.subscription.service;

import com.cmpp.business.subscription.entity.SubSource;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 数据订阅-数据源服务(阶段 9b-4, 对齐旧 SourceAction)。
 *
 * @author licx 2026-12 全新重构
 */
public interface SubSourceService {

    /** 数据源分页(按名称/描述模糊、节点过滤) */
    PageResult<SubSource> page(long pageNum, long pageSize, String keyword, Long nodeId);

    /** 按节点列出全部数据源(订阅管理下拉用) */
    List<SubSource> listByNode(Long nodeId);

    /** 数据源详情 */
    SubSource detail(Long id);

    /** 新建数据源(绑定表单后可自动解析字段清单) */
    SubSource create(SubSource source);

    /** 修改数据源 */
    void update(Long id, SubSource source);

    /** 删除数据源(级联逻辑删除其下订阅) */
    void delete(Long id);

    /** 解析表单设计器字段(对齐旧 SourceAction.fieldList: f_name/f_type/f_length/f_title) */
    List<Map<String, Object>> formFields(Long formId);

    /** 数据源/订阅/推送概览统计 */
    Map<String, Object> stats();

    /** 旧 cmpp_source 幂等导入, 返回 oldId -> 新 id 映射供订阅导入使用 */
    Map<String, Object> importSources(List<Map<String, Object>> sources);
}
