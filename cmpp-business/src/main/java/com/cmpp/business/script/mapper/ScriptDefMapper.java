package com.cmpp.business.script.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.script.entity.ScriptDef;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 脚本定义 Mapper(阶段7)。
 *
 * @author licx
 */
@Mapper
public interface ScriptDefMapper extends BaseMapper<ScriptDef> {

    /**
     * 按旧 legacy_id 查询(含逻辑删除行)。
     * 唯一索引 uk_scr_legacy_id 不区分 deleted, 旧数据重导时需能查到已逻辑删除的残留行并恢复。
     */
    @Select("SELECT * FROM scr_script_def WHERE legacy_id = #{legacyId} LIMIT 1")
    ScriptDef selectByLegacyIdIncludeDeleted(@Param("legacyId") Integer legacyId);

    /** 恢复逻辑删除行(导入幂等 upsert 时使用) */
    @Update("UPDATE scr_script_def SET deleted = 0 WHERE id = #{id}")
    int restoreById(@Param("id") Long id);
}
