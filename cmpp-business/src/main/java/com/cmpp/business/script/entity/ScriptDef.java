package com.cmpp.business.script.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 脚本定义实体(阶段7)
 * <p>开发者: licx 2026-12 全新重构。对应表 scr_script_def。
 * 脚本类型对齐旧 com.ifeng.cmpp.script.ScriptType 的 17 种用途。</p>
 *
 * @author licx
 */
@Data
@TableName("scr_script_def")
public class ScriptDef {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 脚本编码(唯一), 如 common.openAuth */
    private String scriptCode;

    /** 脚本名称 */
    private String scriptName;

    /** 类型: common/form/list/interf/subscribe/task/sysMenu/runtimeConfig/dynPage/process/other 等 */
    private String scriptType;

    /** 业务分类 */
    private String category;

    /** 脚本说明 */
    private String description;

    /** JavaScript 源码 */
    private String content;

    /** 0 停用 1 启用 */
    private Integer status;

    /** 当前版本号 */
    private Integer currentVersion;

    /** manual 新建 / legacy 旧系统迁移 */
    private String source;

    /** 旧 cmpp_script.id */
    private Integer legacyId;

    /** 旧所属节点 */
    private Integer nodeId;

    /** 旧创建人(迁移保留) */
    private String creator;

    private Long createBy;
    private Long updateBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableLogic(value = "0", delval = "1")
    private Integer deleted;
}
