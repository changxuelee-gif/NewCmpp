package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 数据库只读插件(阶段7)。JS 中以 {@code db.query(sql, params)} 调用。
 * <p>安全约束(对齐旧 DataBasePlugin/CmppDBPlugin 的查询能力但收紧):</p>
 * <ul>
 *   <li>仅允许 SELECT / SHOW / EXPLAIN / WITH 开头的只读语句, 拒绝 INSERT/UPDATE/DELETE/DDL;</li>
 *   <li>强制 LIMIT 上限(默认 200 行), 防止全表拉取;</li>
 *   <li>使用平台主数据源 JdbcTemplate, 参数占位符 ? 绑定, 杜绝拼接注入。</li>
 * </ul>
 * 写库/多数据源/外部库(Oracle/Mongo)在阶段9 平台支撑中以受控数据源方式扩展。
 *
 * @author licx
 */
@Component
public class DbReadPlugin implements ScriptPlugin {

    private static final Pattern READ_ONLY = Pattern.compile(
            "^\\s*(select|show|explain|with)\\b", Pattern.CASE_INSENSITIVE);
    private static final int MAX_ROWS = 200;

    private final JdbcTemplate jdbcTemplate;

    public DbReadPlugin(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 执行只读查询, 返回 List&lt;Map&gt;(Rhino 自动转为 JS 数组/对象)。
     *
     * @param sql    只读 SQL, 可用 ? 占位
     * @param params 绑定参数(可为空)
     */
    public List<Map<String, Object>> query(String sql, Object[] params) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL 不能为空");
        }
        String trimmed = sql.trim();
        if (!READ_ONLY.matcher(trimmed).find()) {
            throw new SecurityException("db 插件仅允许 SELECT/SHOW/EXPLAIN/WITH 只读查询, 写操作请走平台受控接口");
        }
        String bounded = appendLimit(trimmed);
        Object[] args = params == null ? new Object[0] : params;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(bounded, args);
        if (rows.size() > MAX_ROWS) {
            return new ArrayList<>(rows.subList(0, MAX_ROWS));
        }
        return rows;
    }

    /** 未传参数的重载, 方便 JS 直接 db.query("select ...") */
    public List<Map<String, Object>> query(String sql) {
        return query(sql, new Object[0]);
    }

    private String appendLimit(String sql) {
        String lower = sql.toLowerCase();
        if (lower.contains(" limit ")) {
            return sql;
        }
        return sql + " LIMIT " + MAX_ROWS;
    }

    @Override
    public String code() {
        return "db";
    }

    @Override
    public String name() {
        return "数据库只读插件";
    }

    @Override
    public String category() {
        return "数据";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "主库只读查询(仅 SELECT/SHOW/EXPLAIN/WITH, 强制 LIMIT 200, ? 参数绑定)。";
    }
}
