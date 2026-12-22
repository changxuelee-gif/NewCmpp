package com.cmpp.business.nodeenv.datasource;

import com.cmpp.business.nodeenv.model.NodeEnvSnapshot;
import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 节点物理数据源连接池管理器(阶段 10c)。
 * <p>
 * 开发者: licx 2026-12 全新重构。从 10a {@link NodeEnvService} 缓存的节点七段配置中读取
 * {@code masterDb/slaveDb}(ip/port/dbname/uname/pwd), 按 {@code 节点:段} 懒加载并缓存 HikariCP 池,
 * 支持预热、池化测试、指标查看、刷新重建与关闭。<b>不替换 Spring 主 DataSource</b>, 仅服务于显式的节点物理库访问。
 * </p>
 * <p>
 * 安全: ① 总开关默认关闭; ② 白名单灰度; ③ 节点库查询仅允许 SELECT/SHOW/EXPLAIN/DESC 只读语句;
 * ④ 状态/指标接口不回显口令; ⑤ 关闭总开关时回收全部节点池。
 * </p>
 */
@Service
public class NodeDataSourceManager {

    private static final Logger log = LoggerFactory.getLogger(NodeDataSourceManager.class);

    private final NodeEnvService nodeEnvService;
    private final NodeDataSourceProperties props;

    /** key = resolvedNodeId + ":" + segment(master/slave) */
    private final Map<String, PoolEntry> pools = new ConcurrentHashMap<>();

    public NodeDataSourceManager(NodeEnvService nodeEnvService, NodeDataSourceProperties props) {
        this.nodeEnvService = nodeEnvService;
        this.props = props;
    }

    /** 池条目: 数据源 + 创建时间(用于状态展示)。 */
    private static final class PoolEntry {
        final HikariDataSource ds;
        final long createdAt;

        PoolEntry(HikariDataSource ds) {
            this.ds = ds;
            this.createdAt = System.currentTimeMillis();
        }
    }

    // ============================ 开关 / 白名单 / 配置 ============================

    public boolean isEnabled() {
        return props.isEnabled();
    }

    public NodeDataSourceProperties getProperties() {
        return props;
    }

    /** 管理端动态更新当前实例配置(重启后回到 application.yml/环境变量默认)。 */
    public synchronized Map<String, Object> updateConfig(Boolean enabled, Boolean routingEnabled, List<String> allowedNodeIds) {
        if (enabled != null) {
            boolean old = props.isEnabled();
            props.setEnabled(enabled);
            if (old && !enabled) {
                // 关闭总开关时回收全部外部节点池, 避免开关关闭后仍持有连接
                closeAll();
                log.info("[阶段10c] 节点动态数据源总开关已关闭, 已回收全部节点连接池");
            }
        }
        if (routingEnabled != null) {
            props.setRoutingEnabled(routingEnabled);
        }
        if (allowedNodeIds != null) {
            List<String> safe = new ArrayList<>();
            for (String id : allowedNodeIds) {
                if (id != null && !id.isBlank()) {
                    safe.add(id.trim());
                }
            }
            props.setAllowedNodeIds(safe);
        }
        return configView();
    }

    public Map<String, Object> configView() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", props.isEnabled());
        m.put("routingEnabled", props.isRoutingEnabled());
        m.put("allowedNodeIds", props.getAllowedNodeIds());
        m.put("maxPoolSize", props.getMaxPoolSize());
        m.put("minIdle", props.getMinIdle());
        m.put("connectionTimeoutMs", props.getConnectionTimeoutMs());
        m.put("idleTimeoutMs", props.getIdleTimeoutMs());
        m.put("maxLifetimeMs", props.getMaxLifetimeMs());
        m.put("note", "默认关闭且不替换中心库; PUT /config 仅当前实例内存生效, 生产请用 CMPP_NODE_DATASOURCE_ENABLED 环境变量。");
        return m;
    }

    private boolean isNodeAllowed(Long resolvedId, String rawInput) {
        List<String> allow = props.getAllowedNodeIds();
        if (allow == null || allow.isEmpty()) {
            return true;
        }
        String sid = String.valueOf(resolvedId);
        return allow.contains(sid) || (rawInput != null && allow.contains(rawInput.trim()));
    }

    // ============================ 池生命周期 ============================

    /** 预热/重建指定节点段连接池, 返回脱敏状态。 */
    public Map<String, Object> initPool(Long nodeId, String segment) {
        if (!props.isEnabled()) {
            throw new IllegalStateException("节点动态数据源总开关未启用(cmpp.node.datasource.enabled=false)，"
                    + "默认不创建外部节点库连接池；如需灰度验证请先在「节点数据源配置」中临时开启。");
        }
        String seg = normalizeSegment(segment);
        Long resolved = requireResolved(nodeId);
        if (!isNodeAllowed(resolved, String.valueOf(nodeId))) {
            throw new IllegalStateException("节点 " + nodeId + " 不在动态数据源灰度白名单内");
        }
        NodeEnvSnapshot snap = nodeEnvService.getSnapshot(resolved);
        if (snap == null) {
            throw new IllegalArgumentException("节点不存在或已删除: " + nodeId);
        }
        Map<String, Object> cfg = dbConfig(snap, seg);
        if (!hasHost(cfg)) {
            throw new IllegalStateException(segmentLabel(seg) + "未配置完整连接信息(ip/port/dbname/uname)，无法建池");
        }

        String key = key(resolved, seg);
        PoolEntry old = pools.remove(key);
        if (old != null) {
            closeQuietly(old.ds);
        }
        HikariDataSource ds = null;
        try {
            ds = createDataSource(resolved, seg, cfg);
            // 建池后立即取连接校验, 失败则回收并抛出(前端按 success=false/异常提示)
            try (Connection conn = ds.getConnection()) {
                if (!conn.isValid(5)) {
                    throw new IllegalStateException("连接校验失败");
                }
            }
            pools.put(key, new PoolEntry(ds));
            log.info("[阶段10c] 节点 {} {} 连接池初始化成功: {}", resolved, seg, target(cfg));
        } catch (Exception e) {
            if (ds != null) {
                closeQuietly(ds);
            }
            throw new IllegalStateException(segmentLabel(seg) + "连接池初始化失败: " + e.getMessage(), e);
        }
        return poolStatus(resolved, seg, snap);
    }

    /** 关闭指定节点段池。 */
    public void closePool(Long nodeId, String segment) {
        Long resolved = requireResolved(nodeId);
        String seg = normalizeSegment(segment);
        PoolEntry entry = pools.remove(key(resolved, seg));
        if (entry != null) {
            closeQuietly(entry.ds);
            log.info("[阶段10c] 节点 {} {} 连接池已关闭", resolved, seg);
        }
    }

    /** 刷新节点全部段池(关闭后下次访问/预热重建)。 */
    public void refreshNode(Long nodeId) {
        Long resolved = requireResolved(nodeId);
        for (String seg : new String[]{"master", "slave"}) {
            PoolEntry entry = pools.remove(key(resolved, seg));
            if (entry != null) {
                closeQuietly(entry.ds);
            }
        }
        log.info("[阶段10c] 节点 {} 全部连接池已刷新(关闭旧池)", resolved);
    }

    @PreDestroy
    public void closeAll() {
        for (Map.Entry<String, PoolEntry> e : pools.entrySet()) {
            closeQuietly(e.getValue().ds);
        }
        pools.clear();
    }

    /** 池化连接测试: 从池中取连接执行 SELECT 1, 返回 success/elapsed/metrics(不抛异常, 对齐 10a testConnection)。 */
    public Map<String, Object> testPool(Long nodeId, String segment) {
        long t0 = System.currentTimeMillis();
        try {
            Map<String, Object> status = initPool(nodeId, segment);
            Long resolved = requireResolved(nodeId);
            String seg = normalizeSegment(segment);
            PoolEntry entry = pools.get(key(resolved, seg));
            String version = null;
            if (entry != null) {
                try (Connection conn = entry.ds.getConnection()) {
                    version = conn.getMetaData().getDatabaseProductVersion();
                }
            }
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("success", true);
            r.put("message", segmentLabel(seg) + "连接池化测试成功 (MySQL " + version + ")");
            r.put("elapsedMs", System.currentTimeMillis() - t0);
            r.put("pool", status);
            return r;
        } catch (Exception e) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("success", false);
            r.put("message", e.getMessage());
            r.put("elapsedMs", System.currentTimeMillis() - t0);
            return r;
        }
    }

    // ============================ 状态 / 指标 ============================

    /** 节点 master/slave 两段配置摘要 + 池状态(不回显口令)。 */
    public Map<String, Object> status(Long nodeId) {
        Long resolved = requireResolved(nodeId);
        NodeEnvSnapshot snap = nodeEnvService.getSnapshot(resolved);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodeId", resolved);
        result.put("nodeCode", snap == null ? null : snap.getNodeCode());
        result.put("nodeName", snap == null ? null : snap.getNodeName());
        result.put("enabled", props.isEnabled());
        result.put("routingEnabled", props.isRoutingEnabled());
        result.put("master", segmentStatus(resolved, "master", snap == null ? null : snap.getMasterDb()));
        result.put("slave", segmentStatus(resolved, "slave", snap == null ? null : snap.getSlaveDb()));
        return result;
    }

    public Map<String, Object> metrics(Long nodeId, String segment) {
        Long resolved = requireResolved(nodeId);
        String seg = normalizeSegment(segment);
        PoolEntry entry = pools.get(key(resolved, seg));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nodeId", resolved);
        m.put("segment", seg);
        if (entry == null) {
            m.put("initialized", false);
            return m;
        }
        m.put("initialized", true);
        m.put("poolName", entry.ds.getPoolName());
        m.put("createdAt", entry.createdAt);
        m.put("readOnly", seg.equals("slave"));
        try {
            var mx = entry.ds.getHikariPoolMXBean();
            if (mx != null) {
                m.put("activeConnections", mx.getActiveConnections());
                m.put("idleConnections", mx.getIdleConnections());
                m.put("totalConnections", mx.getTotalConnections());
                m.put("threadsAwaitingConnection", mx.getThreadsAwaitingConnection());
            }
        } catch (Exception e) {
            m.put("metricsError", e.getMessage());
        }
        return m;
    }

    private Map<String, Object> segmentStatus(Long resolved, String seg, Map<String, Object> cfg) {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean configured = hasHost(cfg);
        m.put("configured", configured);
        m.put("target", configured ? target(cfg) : null);
        m.put("readOnly", seg.equals("slave"));
        PoolEntry entry = pools.get(key(resolved, seg));
        m.put("poolInitialized", entry != null);
        if (entry != null) {
            m.put("poolName", entry.ds.getPoolName());
            m.put("createdAt", entry.createdAt);
            try {
                var mx = entry.ds.getHikariPoolMXBean();
                if (mx != null) {
                    Map<String, Object> metrics = new LinkedHashMap<>();
                    metrics.put("activeConnections", mx.getActiveConnections());
                    metrics.put("idleConnections", mx.getIdleConnections());
                    metrics.put("totalConnections", mx.getTotalConnections());
                    metrics.put("threadsAwaitingConnection", mx.getThreadsAwaitingConnection());
                    m.put("metrics", metrics);
                }
            } catch (Exception ignored) {
                // 指标读取失败不影响状态展示
            }
        }
        return m;
    }

    private Map<String, Object> poolStatus(Long resolved, String seg, NodeEnvSnapshot snap) {
        Map<String, Object> cfg = seg.equals("master") ? snap.getMasterDb() : snap.getSlaveDb();
        return segmentStatus(resolved, seg, cfg);
    }

    // ============================ 显式访问(只读查询) ============================

    /** 从池获取连接(调用方负责关闭, 连接归还池)。池未初始化时懒加载。 */
    public Connection getConnection(Long nodeId, String segment) {
        Long resolved = requireResolved(nodeId);
        String seg = normalizeSegment(segment);
        PoolEntry entry = pools.get(key(resolved, seg));
        if (entry == null) {
            initPool(resolved, seg);
            entry = pools.get(key(resolved, seg));
        }
        if (entry == null) {
            throw new IllegalStateException(segmentLabel(seg) + "连接池不可用");
        }
        try {
            return entry.ds.getConnection();
        } catch (Exception e) {
            throw new IllegalStateException("获取节点 " + seg + " 连接失败: " + e.getMessage(), e);
        }
    }

    /**
     * 节点库只读查询(受控): 仅允许 SELECT/SHOW/EXPLAIN/DESC/DESCRIBE, 结果转 List<LinkedHashMap>。
     * 供管理端核对节点物理库与 10d 迁移适配; 写操作不在本阶段暴露。
     */
    public List<Map<String, Object>> queryForList(Long nodeId, String segment, String sql, List<Object> args) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL 不能为空");
        }
        String trimmed = sql.trim();
        String upper = trimmed.toUpperCase();
        boolean allowed = upper.startsWith("SELECT") || upper.startsWith("SHOW")
                || upper.startsWith("EXPLAIN") || upper.startsWith("DESC") || upper.startsWith("DESCRIBE");
        if (!allowed) {
            throw new IllegalArgumentException("节点数据源仅允许只读查询(SELECT/SHOW/EXPLAIN/DESC)");
        }
        // 去掉末尾分号后若仍含分号, 视为多语句, 拒绝
        String noSemicolon = trimmed.endsWith(";") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
        if (noSemicolon.contains(";")) {
            throw new IllegalArgumentException("不允许一次执行多条 SQL");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection conn = getConnection(nodeId, segment);
             PreparedStatement ps = conn.prepareStatement(noSemicolon)) {
            if (args != null) {
                for (int i = 0; i < args.size(); i++) {
                    ps.setObject(i + 1, args.get(i));
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int n = md.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= n; i++) {
                        Object v = rs.getObject(i);
                        if (v instanceof Timestamp ts) {
                            row.put(md.getColumnLabel(i), ts.toString());
                        } else {
                            row.put(md.getColumnLabel(i), v);
                        }
                    }
                    rows.add(row);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("节点库查询失败: " + e.getMessage(), e);
        }
        return rows;
    }

    // ============================ 内部工具 ============================

    public NodeEnvSnapshot snapshot(Long nodeId) {
        Long resolved = nodeEnvService.resolveNodeId(nodeId);
        return resolved == null ? null : nodeEnvService.getSnapshot(resolved);
    }

    private Long requireResolved(Long nodeId) {
        Long resolved = nodeEnvService.resolveNodeId(nodeId);
        if (resolved == null) {
            throw new IllegalArgumentException("节点不存在: " + nodeId);
        }
        return resolved;
    }

    private String normalizeSegment(String segment) {
        if ("master".equalsIgnoreCase(segment)) {
            return "master";
        }
        if ("slave".equalsIgnoreCase(segment)) {
            return "slave";
        }
        throw new IllegalArgumentException("不支持的数据源段: " + segment + " (仅 master/slave)");
    }

    private Map<String, Object> dbConfig(NodeEnvSnapshot snap, String seg) {
        return "master".equals(seg) ? snap.getMasterDb() : snap.getSlaveDb();
    }

    private boolean hasHost(Map<String, Object> cfg) {
        // 旧节点占位模板常以空字符串 "" 而非 null 表示未填写(如 19001 master 全空),
        // 必须按 trim 后非空判定, 否则会放行到 Hikari 用空用户发起无意义连接。
        // pwd 允许为空(兼容无密码库), 故不纳入必填。开发者 licx 2026-12 阶段10c。
        return cfg != null && nonBlank(cfg.get("ip")) && nonBlank(cfg.get("port"))
                && nonBlank(cfg.get("dbname")) && nonBlank(cfg.get("uname"));
    }

    private boolean nonBlank(Object value) {
        return value != null && !value.toString().trim().isEmpty();
    }

    private String target(Map<String, Object> cfg) {
        if (cfg == null) {
            return null;
        }
        return cfg.get("ip") + ":" + cfg.get("port") + "/" + cfg.getOrDefault("dbname", "");
    }

    private String segmentLabel(String seg) {
        return "master".equals(seg) ? "主库(master)" : "从库(slave)";
    }

    private String key(Long resolvedId, String seg) {
        return resolvedId + ":" + seg;
    }

    private HikariDataSource createDataSource(Long resolvedId, String seg, Map<String, Object> cfg) {
        String ip = cfg.get("ip").toString();
        String port = cfg.get("port").toString();
        String dbname = cfg.getOrDefault("dbname", "").toString();
        String uname = cfg.getOrDefault("uname", "").toString();
        String pwd = cfg.getOrDefault("pwd", "").toString();
        String url = "jdbc:mysql://" + ip + ":" + port + "/" + dbname
                + "?useSSL=false&allowPublicKeyRetrieval=true&connectTimeout=" + props.getConnectionTimeoutMs()
                + "&socketTimeout=" + props.getConnectionTimeoutMs()
                + "&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8";
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(url);
        hc.setUsername(uname);
        hc.setPassword(pwd);
        hc.setPoolName("CmppNodeDs-" + resolvedId + "-" + seg);
        hc.setMaximumPoolSize(props.getMaxPoolSize());
        hc.setMinimumIdle(props.getMinIdle());
        hc.setConnectionTimeout(props.getConnectionTimeoutMs());
        hc.setIdleTimeout(props.getIdleTimeoutMs());
        hc.setMaxLifetime(props.getMaxLifetimeMs());
        // 从库连接设为只读, 对齐旧 master 可写 / slave 只读语义
        hc.setReadOnly("slave".equals(seg));
        return new HikariDataSource(hc);
    }

    private void closeQuietly(HikariDataSource ds) {
        if (ds != null && !ds.isClosed()) {
            try {
                ds.close();
            } catch (Exception e) {
                log.warn("[阶段10c] 关闭节点连接池异常: {}", e.getMessage());
            }
        }
    }
}
