package com.cmpp.business.openapi.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 开放接口定义(阶段 9b-3)。
 * <p>对齐旧库 cmpp_interface(id/name/nodeid/creator/createdate/params/description/reqlogin)。
 * 旧表不含脚本/模板正文(由旧 ScriptService 按节点+类型+业务ID 存储), 本实体在新系统内
 * 直接以 scriptContent/templateContent 承载, 便于后台在线编辑与运行时执行; 同时保留 oldId 幂等键。</p>
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("open_interface")
public class OpenInterface extends BaseEntity {

    /** 旧 cmpp_interface.id(迁移幂等键) */
    private Long oldId;

    /** 所属节点 sys_node.id(新雪花) */
    private Long nodeId;

    /** 旧 nodeid 冗余(如 19001) */
    private Integer oldNodeId;

    /** 接口名称 */
    private String name;

    /** 创建人(旧 creator 文本) */
    private String creator;

    /** 参数描述 JSON 数组(旧 params) */
    private String paramsJson;

    /** 接口说明 */
    private String description;

    /** 是否需要登录: 0 匿名 1 需登录(对齐旧 reqlogin) */
    private Integer reqLogin;

    /** 是否强制 AppKey 签名: 0 否(旧匿名/登录链路) 1 是(阶段14a 商用增强, 旧系统无) */
    private Integer signRequired;

    /** 绑定的字段适配器 open_field_adapter.id(阶段14a 保真旧 XAdapter) */
    private Long adapterId;

    /** 状态: 0 停用 1 启用 */
    private Integer status;

    /** 接口脚本源码(JS/Rhino 沙箱) */
    private String scriptContent;

    /** 输出模板(FreeMarker) */
    private String templateContent;

    /** 来源: legacy / manual */
    private String source;

    /** 累计调用次数(非数据库列, 分页时聚合填充) */
    @TableField(exist = false)
    private Long callCount;
}
