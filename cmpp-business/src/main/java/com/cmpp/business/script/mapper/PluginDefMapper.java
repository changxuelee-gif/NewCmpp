package com.cmpp.business.script.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.script.entity.PluginDef;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 插件定义/归档 Mapper(阶段7)。
 *
 * @author licx
 */
@Mapper
public interface PluginDefMapper extends BaseMapper<PluginDef> {

    /** 按旧 legacy_id 查询(含逻辑删除行), 用于幂等导入恢复 */
    @Select("SELECT * FROM scr_plugin_def WHERE legacy_id = #{legacyId} LIMIT 1")
    PluginDef selectByLegacyIdIncludeDeleted(@Param("legacyId") Integer legacyId);

    /** 恢复逻辑删除行 */
    @Update("UPDATE scr_plugin_def SET deleted = 0 WHERE id = #{id}")
    int restoreById(@Param("id") Long id);
}
