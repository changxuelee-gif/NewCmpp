package com.cmpp.business.openapi.service;

import com.cmpp.business.openapi.entity.OpenInterface;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 开放接口定义服务(阶段 9b-3)。
 * <p>对齐旧 InterfaceManageAction: 列表/详情/新增/修改/删除/脚本模板保存/旧库幂等导入。</p>
 *
 * @author licx
 */
public interface OpenInterfaceService {

    PageResult<OpenInterface> page(long pageNum, long pageSize, String keyword, Long nodeId,
                                    Integer reqLogin, Integer status);

    Map<String, Object> stats();

    OpenInterface detail(Long id);

    OpenInterface create(OpenInterface body);

    OpenInterface update(Long id, OpenInterface body);

    void delete(Long id);

    /** 保存接口脚本源码(旧 saveScript, ScriptType.interf) */
    void saveScript(Long id, String content);

    /** 保存输出模板(旧 saveTemplate, ScriptType.interf_template) */
    void saveTemplate(Long id, String content);

    /** 旧 cmpp_interface 幂等导入(按 old_id upsert) */
    Map<String, Object> importLegacy(List<OpenInterface> list);

    /** 运行时按新主键或旧 ID 查找(先 id 后 old_id) */
    OpenInterface findByIdOrOld(Long idOrOld);
}
