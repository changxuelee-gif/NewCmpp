package com.cmpp.business.script.dto;

import lombok.Data;

/**
 * 脚本定义保存入参(阶段7)。id 为空=新增, 非空=更新。
 *
 * @author licx
 */
@Data
public class ScriptDefSaveDTO {

    /** 更新时传; 新增为空 */
    private Long id;

    private String scriptCode;

    private String scriptName;

    /** 17 类用途之一, 对齐旧 ScriptType */
    private String scriptType;

    private String category;

    private String description;

    /** JavaScript 源码 */
    private String content;

    /** 0 停用 1 启用 */
    private Integer status;

    /** 版本变更说明(保存时写入版本快照) */
    private String changeNote;
}
