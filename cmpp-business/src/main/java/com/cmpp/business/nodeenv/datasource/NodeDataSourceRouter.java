package com.cmpp.business.nodeenv.datasource;

import com.cmpp.business.nodeenv.model.NodeEnvSnapshot;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 节点 master/slave 显式读写分离路由(阶段 10c)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * 旧 cmpp_web 进程内并无透明读写分离(全局唯一中心库 c3p0), master/slave 是节点物理配置;
 * 本路由是<b>受控显式适配层</b>: 业务/管理端在需要访问某节点物理库时显式声明 readOnly,
 * 写操作走 master, 读操作优先 slave、slave 未配置时回退 master(保证从库缺失不阻断读)。
 * 它不替换 Spring 主 DataSource, 因此 MyBatis-Plus/Flyway/Flowable 仍走中心库, 现有链路零影响。
 * </p>
 * <p>
 * 全局透明路由(AbstractRoutingDataSource + @DS 替换主库)留待 10d 节点独立库真正落地、
 * 且完成数据迁移与新旧并行校验后再评估, 本阶段不做高风险全局替换。
 * </p>
 */
@Service
public class NodeDataSourceRouter {

    private final NodeDataSourceManager manager;
    private final NodeDataSourceProperties props;

    public NodeDataSourceRouter(NodeDataSourceManager manager, NodeDataSourceProperties props) {
        this.manager = manager;
        this.props = props;
    }

    /**
     * 选择目标段: 写(readOnly=false)固定 master; 读(readOnly=true)在 routingEnabled 开启且 slave 已配置时走 slave,
     * 否则回退 master。
     */
    public String chooseSegment(Long nodeId, boolean readOnly) {
        if (!readOnly) {
            return "master";
        }
        if (props.isRoutingEnabled()) {
            NodeEnvSnapshot snap = manager.snapshot(nodeId);
            if (snap != null && snap.getSlaveDb() != null
                    && snap.getSlaveDb().get("ip") != null && snap.getSlaveDb().get("port") != null) {
                return "slave";
            }
        }
        return "master";
    }

    /** 只读查询: 按 readOnly 选择 master/slave 后经池化连接执行。 */
    public List<Map<String, Object>> query(Long nodeId, boolean readOnly, String sql, List<Object> args) {
        String segment = chooseSegment(nodeId, readOnly);
        return manager.queryForList(nodeId, segment, sql, args);
    }
}
