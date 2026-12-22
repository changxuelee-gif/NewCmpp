package com.cmpp.common.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 实体基类: 统一主键、审计字段与逻辑删除
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 对应总体方案 5.1 数据库规范: 所有业务表含 id/create_by/create_time/update_by/update_time/deleted。
 * 主键采用雪花算法(ASSIGN_ID), 避免前端 JS 精度丢失(前端按字符串/数字处理, 本项目 Jackson 已将 Long 序列化为 String 见 framework 配置)。
 */
@Data
public abstract class BaseEntity implements Serializable {

    /** 主键(雪花 ID) */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 创建人 ID */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /** 更新人 ID */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    /** 逻辑删除标记: 0 未删除 1 已删除 */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer deleted;
}
