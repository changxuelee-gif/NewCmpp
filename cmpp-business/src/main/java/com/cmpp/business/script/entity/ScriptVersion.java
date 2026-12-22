package com.cmpp.business.script.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 脚本版本快照实体(阶段7)。对应 scr_script_version。
 * 每次保存且源码变化时追加一个版本, 回滚=把目标版本内容复制为最新版本。
 *
 * @author licx
 */
@Data
@TableName("scr_script_version")
public class ScriptVersion {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 脚本定义ID */
    private Long scriptId;

    /** 版本号(从 1 递增) */
    private Integer versionNo;

    /** 该版本源码快照 */
    private String content;

    /** 源码 MD5 */
    private String md5;

    /** 变更说明 */
    private String changeNote;

    private Long createBy;
    private LocalDateTime createTime;
}
