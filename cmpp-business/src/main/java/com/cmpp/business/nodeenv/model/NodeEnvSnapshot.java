package com.cmpp.business.nodeenv.model;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 节点物理环境快照(阶段 10a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。对齐旧 {@code com.ifeng.cmpp.util.env.NodeEnv} 从 cmpp_node
 * 读取的七段 JSON: remote(远程主机) / masterdb(主库) / slavedb(从库) /
 * publicsearch(公网搜索) / privatesearch(内网搜索) / nosql / env(节点环境变量)。
 * 新系统 sys_node 已在阶段 9b-1 承载这七段字段, 本快照为运行时缓存与接口返回的结构化形态。
 * </p>
 */
@Data
public class NodeEnvSnapshot {

    /** 新系统雪花主键(sys_node.id) */
    private Long nodeId;

    /** 节点编码(如 19001), 对应旧 cmpp_node.id 业务编码 */
    private String nodeCode;

    /** 节点名称 */
    private String nodeName;

    /** 旧 cmpp_node.id(迁移溯源) */
    private Long oldId;

    /** 环境: prod/test/dev */
    private String env;

    /** 状态: 0 启用 1 停用 */
    private Integer status;

    /** 远程主机(旧 remote): ip/port/uname/pwd/remoteDeployPath/remoteDataPath */
    private Map<String, Object> remote;

    /** 主库(旧 masterdb): ip/port/uname/pwd/dbname/writable/readable */
    private Map<String, Object> masterDb;

    /** 从库(旧 slavedb) */
    private Map<String, Object> slaveDb;

    /** NoSQL 主机(旧 nosql): ip/port */
    private Map<String, Object> nosql;

    /** 公网搜索主机数组(旧 publicsearch) */
    private List<Map<String, Object>> publicSearch;

    /** 内网搜索主机数组(旧 privatesearch) */
    private List<Map<String, Object>> privateSearch;

    /** 节点环境变量数组(旧 env): [{key,value,desc}] */
    private List<Map<String, Object>> envList;
}
