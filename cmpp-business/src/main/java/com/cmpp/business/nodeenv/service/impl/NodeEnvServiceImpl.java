package com.cmpp.business.nodeenv.service.impl;

import com.cmpp.business.nodeenv.model.NodeEnvSnapshot;
import com.cmpp.business.nodeenv.service.NodeEnvService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 节点物理环境运行时服务实现(阶段 10a)。
 * <p>
 * 开发者: licx 2026-12 全新重构。对齐旧 {@code com.ifeng.cmpp.util.env.NodeEnv}:
 * 启动加载 sys_node 七段 JSON 到内存, refresh 重新读库; setEnv 落库后 refresh 热更新;
 * 旧脚本插件 EnvPlugin 与 FreeMarker {@code <@env>} 指令经本服务按节点+key 取值。
 * </p>
 * <p>
 * 实现层现代化: 旧单例+c3p0+静态 Map 改为 Spring Bean + JdbcTemplate + volatile 缓存;
 * 节点入参兼容新雪花 id / node_code(19001) / old_id, 旧脚本迁移后无需改传参。
 * 连接探测不引入 SSH/Jedis/Solr 客户端等新依赖: JDBC 走 mysql 驱动, 搜索走 JDK HttpClient,
 * NoSQL/远程走 TCP 端口连通; 深度协议适配(SSH 部署/SolrCloud/Memcached)在阶段 10c/10d。
 * </p>
 */
@Service
public class NodeEnvServiceImpl implements NodeEnvService {

    private static final Logger log = LoggerFactory.getLogger(NodeEnvServiceImpl.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 节点环境缓存: key = sys_node.id 雪花主键 */
    private volatile Map<Long, NodeEnvSnapshot> cache = new HashMap<>();

    /** 可选: 节点环境变更后通知独立 CmppTask/部署服务刷新(对齐旧 cmpp.daemonize.baseurl) */
    @Value("${cmpp.node.env.notify-url:}")
    private String notifyUrl;

    public NodeEnvServiceImpl(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void init() {
        try {
            refresh();
        } catch (Exception e) {
            // 启动期库表未就绪不应阻断应用启动(与旧 NodeEnv 构造器容错一致)
            log.warn("[阶段10a] NodeEnv 初始加载失败, 稍后可手动 refresh: {}", e.getMessage());
        }
    }

    @Override
    public synchronized void refresh() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id,node_code,node_name,old_id,env,status,remote_json,master_db_json," +
                        "slave_db_json,public_search_json,private_search_json,nosql_json,env_json " +
                        "FROM sys_node WHERE deleted=0");
        Map<Long, NodeEnvSnapshot> loaded = new HashMap<>();
        for (Map<String, Object> row : rows) {
            NodeEnvSnapshot s = parseRow(row);
            if (s.getNodeId() != null) {
                loaded.put(s.getNodeId(), s);
            }
        }
        this.cache = loaded;
        log.info("[阶段10a] NodeEnv 缓存刷新完成: {} 个节点", loaded.size());
        notifyRemoteRefresh();
    }

    @Override
    public Long resolveNodeId(Long input) {
        if (input == null) {
            return null;
        }
        // 1) 雪花 id 命中缓存
        if (cache.containsKey(input)) {
            return input;
        }
        // 2) 库内按 node_code / old_id / id 兜底(兼容旧脚本传 19001 业务编码)
        try {
            List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT id FROM sys_node WHERE deleted=0 AND (id=? OR node_code=? OR old_id=?) LIMIT 1",
                    Long.class, input, String.valueOf(input), input);
            if (!ids.isEmpty()) {
                return ids.get(0);
            }
        } catch (Exception e) {
            log.warn("[阶段10a] resolveNodeId 查库失败 input={}: {}", input, e.getMessage());
        }
        return null;
    }

    @Override
    public NodeEnvSnapshot getSnapshot(Long nodeId) {
        Long id = resolveNodeId(nodeId);
        if (id == null) {
            return null;
        }
        NodeEnvSnapshot s = cache.get(id);
        if (s != null) {
            return s;
        }
        // 缓存未命中(如停用节点)时查库解析一次, 不污染缓存
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id,node_code,node_name,old_id,env,status,remote_json,master_db_json," +
                        "slave_db_json,public_search_json,private_search_json,nosql_json,env_json " +
                        "FROM sys_node WHERE deleted=0 AND id=? LIMIT 1", id);
        return rows.isEmpty() ? null : parseRow(rows.get(0));
    }

    @Override
    public List<Map<String, Object>> listEnv(Long nodeId) {
        NodeEnvSnapshot s = getSnapshot(nodeId);
        return s == null || s.getEnvList() == null ? new ArrayList<>() : s.getEnvList();
    }

    @Override
    public Map<String, Object> getEnvItem(Long nodeId, String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        NodeEnvSnapshot s = getSnapshot(nodeId);
        if (s == null || s.getEnvList() == null) {
            return null;
        }
        for (Map<String, Object> item : s.getEnvList()) {
            Object k = item.get("key");
            if (k != null && key.equals(k.toString())) {
                return item;
            }
        }
        return null;
    }

    @Override
    public String getEnvValue(Long nodeId, String key) {
        Map<String, Object> item = getEnvItem(nodeId, key);
        if (item != null && item.get("value") != null) {
            return item.get("value").toString();
        }
        return null;
    }

    @Override
    public synchronized void setEnv(Long nodeId, String key, String value, String desc) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("环境变量 key 不能为空");
        }
        Long id = requireNodeId(nodeId);
        List<Map<String, Object>> envList = currentEnvList(id);
        boolean exists = false;
        for (Map<String, Object> item : envList) {
            Object k = item.get("key");
            if (k != null && key.equals(k.toString())) {
                item.put("value", value == null ? "" : value);
                item.put("desc", desc == null ? "" : desc);
                exists = true;
                break;
            }
        }
        if (!exists) {
            Map<String, Object> add = new LinkedHashMap<>();
            add.put("key", key);
            add.put("value", value == null ? "" : value);
            add.put("desc", desc == null ? "" : desc);
            envList.add(add);
        }
        updateEnvJson(id, envList);
        refresh();
    }

    @Override
    public synchronized void saveEnvBatch(Long nodeId, List<Map<String, Object>> envList) {
        Long id = requireNodeId(nodeId);
        List<Map<String, Object>> safe = new ArrayList<>();
        if (envList != null) {
            for (Map<String, Object> item : envList) {
                if (item == null) {
                    continue;
                }
                Object key = item.get("key");
                if (key == null || key.toString().isBlank()) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("key", key.toString());
                row.put("value", item.get("value") == null ? "" : item.get("value").toString());
                row.put("desc", item.get("desc") == null ? "" : item.get("desc").toString());
                safe.add(row);
            }
        }
        updateEnvJson(id, safe);
        refresh();
    }

    @Override
    public synchronized void deleteEnvItem(Long nodeId, String key) {
        Long id = requireNodeId(nodeId);
        List<Map<String, Object>> envList = currentEnvList(id);
        envList.removeIf(item -> {
            Object k = item.get("key");
            return k != null && key.equals(k.toString());
        });
        updateEnvJson(id, envList);
        refresh();
    }

    @Override
    public Map<String, Object> testConnection(Long nodeId, String segment) {
        Long id = requireNodeId(nodeId);
        NodeEnvSnapshot s = getSnapshot(id);
        if (s == null) {
            return result(false, "节点不存在或已删除", null, 0);
        }
        long t0 = System.currentTimeMillis();
        Map<String, Object> cfg;
        String target;
        switch (segment == null ? "" : segment) {
            case "master":
                cfg = s.getMasterDb();
                target = hostPort(cfg);
                return testJdbc(cfg, "主库", t0);
            case "slave":
                cfg = s.getSlaveDb();
                target = hostPort(cfg);
                return testJdbc(cfg, "从库", t0);
            case "publicSearch":
                cfg = firstOrNull(s.getPublicSearch());
                target = hostPort(cfg);
                return testHttp(cfg, "公网搜索", t0);
            case "privateSearch":
                cfg = firstOrNull(s.getPrivateSearch());
                target = hostPort(cfg);
                return testHttp(cfg, "内网搜索", t0);
            case "nosql":
                cfg = s.getNosql();
                target = hostPort(cfg);
                return testTcp(cfg, "NoSQL", t0);
            case "remote":
                cfg = s.getRemote();
                target = hostPort(cfg);
                return testTcp(cfg, "远程主机", t0);
            default:
                return result(false, "不支持的探测段: " + segment, null, 0);
        }
    }

    // ============================ 内部方法 ============================

    private Long requireNodeId(Long nodeId) {
        Long id = resolveNodeId(nodeId);
        if (id == null) {
            throw new IllegalArgumentException("节点不存在: " + nodeId);
        }
        return id;
    }

    private List<Map<String, Object>> currentEnvList(Long id) {
        NodeEnvSnapshot s = cache.get(id);
        if (s != null && s.getEnvList() != null) {
            // 返回副本, 避免直接改缓存对象
            List<Map<String, Object>> copy = new ArrayList<>();
            for (Map<String, Object> item : s.getEnvList()) {
                copy.add(new LinkedHashMap<>(item));
            }
            return copy;
        }
        List<Map<String, Object>> fromDb = listEnv(id);
        return new ArrayList<>(fromDb);
    }

    private void updateEnvJson(Long id, List<Map<String, Object>> envList) {
        try {
            String json = objectMapper.writeValueAsString(envList);
            int rows = jdbcTemplate.update("UPDATE sys_node SET env_json=? WHERE id=? AND deleted=0", json, id);
            if (rows == 0) {
                throw new IllegalStateException("更新节点环境变量失败, 节点不存在: " + id);
            }
        } catch (Exception e) {
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("序列化环境变量失败: " + e.getMessage(), e);
        }
    }

    private NodeEnvSnapshot parseRow(Map<String, Object> row) {
        NodeEnvSnapshot s = new NodeEnvSnapshot();
        s.setNodeId(asLong(row.get("id")));
        s.setNodeCode(asString(row.get("node_code")));
        s.setNodeName(asString(row.get("node_name")));
        s.setOldId(asLong(row.get("old_id")));
        s.setEnv(asString(row.get("env")));
        s.setStatus(asInteger(row.get("status")));
        s.setRemote(toMap(asString(row.get("remote_json"))));
        s.setMasterDb(toMap(asString(row.get("master_db_json"))));
        s.setSlaveDb(toMap(asString(row.get("slave_db_json"))));
        s.setNosql(toMap(asString(row.get("nosql_json"))));
        s.setPublicSearch(toList(asString(row.get("public_search_json"))));
        s.setPrivateSearch(toList(asString(row.get("private_search_json"))));
        s.setEnvList(toList(asString(row.get("env_json"))));
        return s;
    }

    private Map<String, Object> toMap(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("[阶段10a] 节点 JSON 对象解析失败: {}", e.getMessage());
            return null;
        }
    }

    private List<Map<String, Object>> toList(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<Map<String, Object>> list = objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
            return list == null ? new ArrayList<>() : list;
        } catch (Exception e) {
            log.warn("[阶段10a] 节点 JSON 数组解析失败: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private Map<String, Object> firstOrNull(List<Map<String, Object>> list) {
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    private String hostPort(Map<String, Object> cfg) {
        if (cfg == null) {
            return null;
        }
        Object ip = cfg.get("ip");
        Object port = cfg.get("port");
        return ip == null ? null : ip + ":" + (port == null ? "" : port);
    }

    private Map<String, Object> testJdbc(Map<String, Object> cfg, String label, long t0) {
        if (cfg == null || cfg.get("ip") == null || cfg.get("port") == null) {
            return result(false, label + "未配置 ip/port", null, System.currentTimeMillis() - t0);
        }
        String ip = cfg.get("ip").toString();
        String port = cfg.get("port").toString();
        String dbname = cfg.getOrDefault("dbname", "").toString();
        String uname = cfg.getOrDefault("uname", "").toString();
        String pwd = cfg.getOrDefault("pwd", "").toString();
        String url = "jdbc:mysql://" + ip + ":" + port + "/" + (dbname == null ? "" : dbname)
                + "?useSSL=false&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=5000"
                + "&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8";
        try (Connection conn = DriverManager.getConnection(url, uname, pwd)) {
            String version = conn.getMetaData().getDatabaseProductVersion();
            return result(true, label + " JDBC 连接成功 (MySQL " + version + ")", ip + ":" + port,
                    System.currentTimeMillis() - t0);
        } catch (Exception e) {
            return result(false, label + " JDBC 连接失败: " + e.getMessage(), ip + ":" + port,
                    System.currentTimeMillis() - t0);
        }
    }

    private Map<String, Object> testHttp(Map<String, Object> cfg, String label, long t0) {
        if (cfg == null || cfg.get("ip") == null || cfg.get("port") == null) {
            return result(false, label + "未配置 ip/port", null, System.currentTimeMillis() - t0);
        }
        String target = hostPort(cfg);
        String url = "http://" + target + "/";
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).GET().build();
            HttpResponse<Void> resp = client.send(req, HttpResponse.BodyHandlers.discarding());
            // 任意 HTTP 响应(含 404/401)都说明端口与 HTTP 服务可达; Solr core 级校验在阶段10d
            return result(true, label + " HTTP 服务可达, 状态码 " + resp.statusCode() + " (core 级检索校验在阶段10d)",
                    target, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            return result(false, label + " HTTP 连接失败: " + e.getMessage(), target,
                    System.currentTimeMillis() - t0);
        }
    }

    private Map<String, Object> testTcp(Map<String, Object> cfg, String label, long t0) {
        if (cfg == null || cfg.get("ip") == null || cfg.get("port") == null) {
            return result(false, label + "未配置 ip/port", null, System.currentTimeMillis() - t0);
        }
        String ip = cfg.get("ip").toString();
        int port = asInt(cfg.get("port"));
        String target = ip + ":" + port;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), 3000);
            return result(true, label + " TCP 端口连通", target, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            return result(false, label + " TCP 连接失败: " + e.getMessage(), target,
                    System.currentTimeMillis() - t0);
        }
    }

    private Map<String, Object> result(boolean success, String message, String target, long elapsedMs) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("success", success);
        r.put("message", message);
        r.put("target", target);
        r.put("elapsedMs", elapsedMs);
        return r;
    }

    /** 对齐旧 NodeEnv.refreshCmppTaskNodeEnv: 可选通知独立任务/部署服务刷新, 失败仅告警不阻断 */
    private void notifyRemoteRefresh() {
        if (notifyUrl == null || notifyUrl.isBlank()) {
            return;
        }
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(notifyUrl)).timeout(Duration.ofSeconds(4)).GET().build();
            client.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            log.warn("[阶段10a] 通知远程节点环境刷新失败(不影响本地缓存): {}", e.getMessage());
        }
    }

    private Long asLong(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer asInteger(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int asInt(Object v) {
        Integer i = asInteger(v);
        return i == null ? 0 : i;
    }

    private String asString(Object v) {
        return v == null ? null : v.toString();
    }
}
