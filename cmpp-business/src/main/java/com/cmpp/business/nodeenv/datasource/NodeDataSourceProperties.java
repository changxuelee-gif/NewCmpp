package com.cmpp.business.nodeenv.datasource;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 节点动态数据源配置(阶段 10c)。
 * <p>
 * 开发者: licx 2026-12 全新重构 CMPP。
 * 忠实背景: 旧 cmpp_web 进程内只持有全局唯一 c3p0 主库(中心 fmdb), {@code cmpp_node.masterdb/slavedb}
 * 仅作为节点物理库配置元数据(供展示/连接测试/独立 dynetty/DynPlus 发布服务使用), 旧平台并未在 Web 进程内
 * 按节点做透明读写分离路由。因此本阶段采用<b>默认关闭、显式受控、不替换 Spring 主 DataSource</b> 的适配层:
 * 仅在管理端显式预热/查询节点物理库时按需创建 Hikari 连接池, 绝不影响 MyBatis-Plus/Flyway/Flowable 既有单库链路。
 * </p>
 * <p>
 * 配置前缀 {@code cmpp.node.datasource}，环境变量可覆盖，例如
 * {@code CMPP_NODE_DATASOURCE_ENABLED=true}。管理端 PUT /config 可在当前实例内存临时开关(重启回到配置文件默认)。
 * </p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "cmpp.node.datasource")
public class NodeDataSourceProperties {

    /** 节点外部物理库连接池总开关, 默认 false(关闭时不允许创建节点 master/slave 池, 中心库行为不变)。 */
    private boolean enabled = false;

    /**
     * 可选读写分离显式路由开关(预留)。本阶段不做全局 AbstractRoutingDataSource 替换主库,
     * 仅控制 {@link NodeDataSourceRouter} 的读优先 slave 策略是否允许; 默认 false 时读也走 master。
     */
    private boolean routingEnabled = false;

    /** 灰度节点白名单(雪花 id / node_code / old_id 均可); 为空表示不限制, 但节点仍须配置 master/slave 连接信息。 */
    private List<String> allowedNodeIds = new ArrayList<>();

    /** 每个节点段(master/slave)连接池最大连接数。 */
    private int maxPoolSize = 8;

    /** 最小空闲连接数。 */
    private int minIdle = 1;

    /** 获取连接超时(毫秒)。 */
    private long connectionTimeoutMs = 5000L;

    /** 空闲连接存活时间(毫秒)。 */
    private long idleTimeoutMs = 600_000L;

    /** 连接最大生命周期(毫秒), 需小于 MySQL wait_timeout。 */
    private long maxLifetimeMs = 1_800_000L;
}
