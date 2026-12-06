package com.printflow.communication;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Thin helper over JdbcClient: rows come back as camelCase maps, ready to serialise as JSON. */
@Component
public class Db {
    public final JdbcClient jdbc;
    public Db(JdbcClient jdbc) { this.jdbc = jdbc; }

    public static String camel(String s) {
        StringBuilder b = new StringBuilder(); boolean up = false;
        for (char c : s.toLowerCase().toCharArray()) { if (c == '_') up = true; else { b.append(up ? Character.toUpperCase(c) : c); up = false; } }
        return b.toString();
    }

    static Map<String, Object> row(ResultSet rs, int i) throws SQLException {
        ResultSetMetaData md = rs.getMetaData(); Map<String, Object> m = new LinkedHashMap<>();
        for (int c = 1; c <= md.getColumnCount(); c++) { Object v = rs.getObject(c); if (v != null) m.put(camel(md.getColumnLabel(c)), v); }
        return m;
    }

    public List<Map<String, Object>> list(String sql, Map<String, Object> p) {
        JdbcClient.StatementSpec s = jdbc.sql(sql); for (var e : p.entrySet()) s = s.param(e.getKey(), e.getValue());
        return s.query(Db::row).list();
    }
    public Optional<Map<String, Object>> one(String sql, Map<String, Object> p) { var l = list(sql, p); return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0)); }
    public int exec(String sql, Map<String, Object> p) {
        JdbcClient.StatementSpec s = jdbc.sql(sql); for (var e : p.entrySet()) s = s.param(e.getKey(), e.getValue());
        return s.update();
    }
    public long count(String sql, Map<String, Object> p) { return ((Number) list(sql, p).get(0).values().iterator().next()).longValue(); }

    public static Map<String, Object> m(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m;
    }
}
