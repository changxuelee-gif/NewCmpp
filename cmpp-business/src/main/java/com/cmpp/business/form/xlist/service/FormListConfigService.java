package com.cmpp.business.form.xlist.service;

import com.cmpp.business.form.xlist.entity.FormListConfig;
import com.cmpp.business.form.xlist.entity.FormListConfigVersion;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * XList 列表视图配置服务(保真旧 cmpp_listConfig / XListAction / ListConfigAction)。
 * <p>开发者: licx 2026-12 全新重构</p>
 * 设计时: 分页/详情/新增/更新/删除/复制/版本快照与回滚;
 * 运行时: 配置清洗下发(runtime-config) + 三类数据源取数(default/sql/url) + 服务端脚本注入。
 */
public interface FormListConfigService {

    /** 设计时分页(按节点/表单/关键字) */
    PageResult<FormListConfig> page(long pageNum, long pageSize, Long nodeId, Long formId, String keyword);

    /** 详情(含完整 configJson) */
    FormListConfig detail(Long id);

    /** 新增(旧 listId=0 语义), 返回新主键 */
    Long create(FormListConfig config);

    /** 更新(旧 listId!=0 语义), version+1 并写快照 */
    Long update(FormListConfig config);

    /** 删除(旧 delListConfig, 逻辑删主表, 版本留档审计) */
    void delete(Long id);

    /** 复制为 _copy(旧 copyListConfig) */
    Long copy(Long id);

    /** 版本历史(旧设计器"历史记录") */
    List<FormListConfigVersion> versions(Long id);

    /** 回滚到指定版本(快照复制为当前配置并再写一条新版本) */
    void rollback(Long id, Long versionId);

    /** 运行时配置下发(复刻旧 ListConfig.getConfig 清洗: 移除设计时/脚本字段, 按钮去 script) */
    Map<String, Object> runtimeConfig(Long id);

    /**
     * 运行时取数(旧 XListAction.data)。
     *
     * @param id      列表配置 ID
     * @param query   pageNum/pageSize/start/limit/keyword/wheres/sorts/ids
     * @param publicEntry true=免业务权限入口(xlist_noauth, 仅登录); false=鉴权入口(xlist_auth)
     */
    Map<String, Object> fetchData(Long id, Map<String, Object> query, boolean publicEntry);

    /** 服务端脚本注入(旧 XListAction.runScript/serverScript, Rhino 原地二次处理 data) */
    Map<String, Object> runScript(Long id, Map<String, Object> body);
}
