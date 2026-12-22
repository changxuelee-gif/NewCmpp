package com.cmpp.business.script.service;

import com.cmpp.business.script.dto.ScriptDefSaveDTO;
import com.cmpp.business.script.entity.ScriptDef;
import com.cmpp.business.script.entity.ScriptVersion;
import com.cmpp.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 脚本定义服务(阶段7): CRUD、版本快照、回滚、启停、旧 cmpp_script 元数据迁移。
 *
 * @author licx
 */
public interface ScriptDefService {

    PageResult<ScriptDef> page(long pageNum, long pageSize, String keyword, String scriptType, Integer status, String source);

    ScriptDef detail(Long id);

    /** 新增/更新; 源码变化时自动追加版本快照, 返回脚本ID */
    Long save(ScriptDefSaveDTO dto, Long operatorId);

    void remove(Long id);

    List<ScriptVersion> versions(Long scriptId);

    /** 回滚到指定版本: 把目标版本内容复制为最新版本 */
    void rollback(Long scriptId, Integer versionNo, String changeNote, Long operatorId);

    void toggleStatus(Long id, Integer status);

    /** 旧 cmpp_script(44 条元数据)幂等导入, 返回 total/created/updated/failed */
    Map<String, Object> importLegacyScripts(List<Map<String, Object>> items);
}
