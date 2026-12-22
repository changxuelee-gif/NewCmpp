package com.cmpp.business.form.service;

import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 表单引擎服务(阶段1: 定义+数据 CRUD; 阶段2: 设计器发布/校验提交/版本快照;
 * 阶段5: 旧配置导入/列表视图动态查询/CSV 导出/frm_* 批量迁移与批次回滚/钩子)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public interface FormService {

    /** 分页查询表单定义 */
    PageResult<FormDef> pageForms(long pageNum, long pageSize, String keyword, Long nodeId);

    /**
     * 运行时门户专用: 仅分页查询已发布(status=1)表单, 供业务人员填报。
     * 草稿/未发布表单不进入运行时(忠实旧 runtime 只列可填报表单的操作语义)。
     * 节点授权校验与行级 data_scope 与 {@link #pageForms} 一致(阶段9b-6b-2a/2b)。
     */
    PageResult<FormDef> pagePublishedForms(long pageNum, long pageSize, String keyword, Long nodeId);

    /** 表单定义详情 */
    FormDef getForm(Long id);

    /** 新增/更新表单定义(草稿保存不递增版本, 版本仅在发布时递增), 返回主键 */
    Long saveForm(FormDef form);

    /** 删除表单定义(逻辑删除) */
    void deleteForm(Long id);

    /**
     * 发布表单: status=1、version+1, 并写一条 form_def_version 快照。
     *
     * @return 发布后的新版本号
     */
    Integer publishForm(Long id);

    /** 分页查询某表单的业务数据(支持 search_text/data_json 关键字) */
    PageResult<FormData> pageData(Long formId, long pageNum, long pageSize, String keyword);

    /**
     * 阶段5: 列表视图驱动的分页查询。
     *
     * @param filters   动态字段过滤(字段名 -> 模糊值), 字段必须在表单 Schema 白名单内
     * @param sortField  排序字段(白名单), 为空按 id 倒序
     * @param sortOrder  asc/desc
     */
    PageResult<FormData> pageData(Long formId, long pageNum, long pageSize, String keyword,
                                  Map<String, String> filters, String sortField, String sortOrder);

    /** 新增/更新表单数据(阶段1 裸保存, 不做 Schema 校验) */
    Long saveData(FormData data);

    /**
     * 按设计器 Schema 校验并提交表单数据; 校验失败抛 BusinessException(20005) 并携带字段错误。
     *
     * @return 落库后的表单数据(含雪花 id)
     */
    FormData submitData(FormData data);

    /** 表单数据详情 */
    FormData getDataDetail(Long id);

    /** 删除表单数据 */
    void deleteData(Long id);

    /**
     * 阶段5: 导入旧 CMPP 表单配置(cmpp_formconfig 原始 config), 后端转换为新 Schema 并按 formCode 幂等 upsert。
     *
     * @param forms 每项含 formCode/formName/tableName/nodeId/legacyConfig
     * @return 每项导入结果 {formCode, formId, action=created/updated, fieldCount}
     */
    List<Map<String, Object>> importLegacyForms(List<Map<String, Object>> forms);

    /**
     * 阶段5: 通用表单定义导入(已转换的新 configJson), 按 formCode 幂等 upsert。
     */
    List<Map<String, Object>> importForms(List<FormDef> forms);

    /**
     * 阶段5: 按列表视图配置导出 CSV(UTF-8 BOM, Excel 可直接打开)。
     *
     * @return CSV 字节内容(含 BOM)
     */
    byte[] exportCsv(Long formId, String keyword, Map<String, String> filters,
                     String sortField, String sortOrder);

    /**
     * 阶段5: frm_* 历史数据批量导入(迁移器调用), 逐行校验、规范化、批量落库。
     *
     * @param formId         目标表单定义 ID
     * @param batchId        迁移批次 ID(用于回滚)
     * @param rows           数据行(字段名 -> 值)
     * @param skipValidation 迁移保真模式: true 时跳过必填/选项等严格 Schema 校验
     *                       (旧库历史数据可能含 null/脏值, 须先全量入库再清洗), 仅做序列化落库
     * @return {total, success, failed, errors:[{index,message}]}
     */
    Map<String, Object> importDataBatch(Long formId, String batchId, List<Map<String, Object>> rows,
                                        boolean skipValidation);

    /**
     * 阶段5: 按迁移批次回滚(物理删除该 batch_id 的 form_data, 迁移演练/纠错用)。
     *
     * @return 删除行数
     */
    int rollbackBatch(String batchId);
}
