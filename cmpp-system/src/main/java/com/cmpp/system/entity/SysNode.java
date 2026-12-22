package com.cmpp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 频道/节点(对应旧库 cmpp_node 的 11 个节点: 19001 凤凰FM主生产 等)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 多频道共享库 + node_id 行级隔离(ADR-08); 旧节点编码(如 19001)保留在 node_code 便于迁移映射。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_node")
public class SysNode extends BaseEntity {

    /** 旧系统节点编码(如 19001), 迁移时对齐 */
    private String nodeCode;
    /** 节点名称 */
    private String nodeName;
    /** 对外域名(如 ifm.ifeng.com) */
    private String domain;
    /** 环境: prod/test/dev */
    private String env;
    /** 状态: 0 启用 1 停用 */
    private Integer status;
    /** 备注 */
    private String remark;

    /**
     * 设计时欢迎页 URL(阶段16, 对齐旧 developMgr read/writeDevelopConfig.welcomeUrl)。
     * 旧系统以 ScriptType.developConfig(bizId=nodeId) 存脚本配置; 新系统落节点列,
     * 设计时外壳(/dashboard)可据此打开节点专属欢迎页。与运行时 node_portal_config.welcomeUrl 职责分离。
     */
    private String developWelcomeUrl;

    // ===== 阶段9b-1: 旧 cmpp_node 部署/环境拓扑 JSON(licx 2026-12) =====
    /** 旧 cmpp_node.id(业务节点编码, 如 19001); 迁移幂等键 */
    private Long oldId;
    /** 旧 remote 远程主机 JSON */
    private String remoteJson;
    /** 旧 masterdb 主库 JSON */
    private String masterDbJson;
    /** 旧 slavedb 从库 JSON */
    private String slaveDbJson;
    /** 旧 publicsearch 公网搜索主机 JSON 数组 */
    private String publicSearchJson;
    /** 旧 privatesearch 内网搜索主机 JSON 数组 */
    private String privateSearchJson;
    /** 旧 nosql NoSQL 主机 JSON */
    private String nosqlJson;
    /** 旧 env 节点环境键值 JSON 数组 */
    private String envJson;
}
