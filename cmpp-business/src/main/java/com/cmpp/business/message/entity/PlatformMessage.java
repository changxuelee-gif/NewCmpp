package com.cmpp.business.message.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 平台站内消息 / 公告(阶段9b-1)
 * <p>
 * 对应旧库 cmpp_message(id,title,nodeid,creator,createdate,enddate,content);
 * 旧秒级 createdate/enddate 在迁移时转换为 datetime, nodeid 映射到 sys_node.id。
 * 开发者: licx 2026-12 全新重构。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("platform_message")
public class PlatformMessage extends BaseEntity {

    /** 消息标题 */
    private String title;

    /** 消息正文 */
    private String content;

    /** 关联 sys_node.id(新主键); NULL 表示全局消息 */
    private Long nodeId;

    /** 旧 cmpp_node.id(19001 等), 迁移冗余 */
    private Long oldNodeId;

    /** 节点名称冗余 */
    private String nodeName;

    /** 创建人(登录主体; 迁移数据保留旧 creator 文本, 如"李昌雪") */
    private String creator;

    /** 过期时间; NULL 表示永久有效。统一空格格式, 与 BaseEntity/前端提交保持一致 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime expireTime;

    /** 状态: 0 有效 1 手动失效 */
    private Integer status;

    /** 来源: manual / legacy */
    private String source;

    /** 旧 cmpp_message.id, 迁移幂等键 */
    private Long legacyId;

    /** 非持久化: 发送时按天数计算过期时间(0/空=永久) */
    @TableField(exist = false)
    private Integer expireDays;
}
