package com.cmpp.business.openapi.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 开放接口字段适配器(阶段14a · 保真旧 XAdapterAction/AdapterService)。
 * <p>旧系统配置存于节点环境变量 KEY_docFieldAdapterCfg/KEY_columnFieldAdapterCfg:
 * {@code {sysFormId, localFormId, listId, map:{外部字段:内部字段}}}, 并由 common.docsysform 等脚本做转换。
 * 新系统独立成表, 便于后台管理、在线测试与迁移; 运行时复用阶段13b XList 取数与 Rhino 脚本。</p>
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("open_field_adapter")
public class OpenFieldAdapter extends BaseEntity {

    /** 所属节点 */
    private Long nodeId;

    /** 适配器编码(节点内唯一, 如 doc/column/custom) */
    private String adapterCode;

    /** 适配器名称 */
    private String adapterName;

    /** 类型: doc 文章 / column 栏目 / custom 自定义 */
    private String adapterType;

    /** 旧 sysFormId: 对外视图表单 */
    private Long sysFormId;

    /** 旧 localFormId: 本地数据表单 */
    private Long localFormId;

    /** 关联 form_list_config.id(阶段13b XList) */
    private Long listId;

    /** 字段映射 JSON: {外部字段:内部字段} */
    private String fieldMap;

    /** 服务端转换脚本 key(旧 common.docsysform/common.columnsysform) */
    private String inScriptKey;

    /** 0 停用 1 启用 */
    private Integer status;

    /** 备注 */
    private String remark;
}
