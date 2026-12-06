package com.printflow.notification;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationStore {
    public record Item(UUID id, String type, String severity, String title, String body, String link, String source,
                       String recipientUser, String recipientRole, long createdAt, boolean read) {}

    private final JdbcClient db;
    public NotificationStore(JdbcClient db) { this.db = db; }

    /** Inserts unless the (dedupKey, recipient) pair exists. Returns true when a row was created. */
    public boolean publish(String user, String role, String type, String severity, String title, String body, String link, String source, String dedupKey) {
        if (dedupKey != null) {
            int n = db.sql("SELECT count(*) FROM notifications WHERE dedup_key = :k AND coalesce(recipient_user,'') = :u AND coalesce(recipient_role,'') = :r")
                .param("k", dedupKey).param("u", user == null ? "" : user).param("r", role == null ? "" : role).query(Integer.class).single();
            if (n > 0) return false;
        }
        db.sql("INSERT INTO notifications(id, recipient_user, recipient_role, type, severity, title, body, link, source, dedup_key, created_at) VALUES (:id,:u,:r,:t,:s,:ti,:b,:l,:so,:d,:c)")
            .param("id", UUID.randomUUID()).param("u", user).param("r", role).param("t", type).param("s", severity).param("ti", title)
            .param("b", body).param("l", link).param("so", source).param("d", dedupKey).param("c", System.currentTimeMillis()).update();
        return true;
    }

    private static final String VISIBLE = "(n.recipient_user = :me OR n.recipient_role IN (:roles)) AND n.type NOT IN (SELECT type FROM notification_prefs WHERE username = :me AND muted = TRUE)";

    public List<Item> list(String me, Collection<String> roles, boolean unreadOnly, int limit) {
        String sql = "SELECT n.*, (SELECT count(*) FROM notification_reads r WHERE r.notification_id = n.id AND r.username = :me) AS rd FROM notifications n WHERE " + VISIBLE
            + (unreadOnly ? " AND NOT EXISTS (SELECT 1 FROM notification_reads r WHERE r.notification_id = n.id AND r.username = :me)" : "")
            + " ORDER BY n.created_at DESC LIMIT :lim";
        return db.sql(sql).param("me", me).param("roles", roles.isEmpty() ? List.of("-") : roles).param("lim", limit)
            .query((rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("severity"), rs.getString("title"), rs.getString("body"),
                rs.getString("link"), rs.getString("source"), rs.getString("recipient_user"), rs.getString("recipient_role"), rs.getLong("created_at"), rs.getInt("rd") > 0)).list();
    }

    public int unread(String me, Collection<String> roles) {
        return db.sql("SELECT count(*) FROM notifications n WHERE " + VISIBLE + " AND NOT EXISTS (SELECT 1 FROM notification_reads r WHERE r.notification_id = n.id AND r.username = :me)")
            .param("me", me).param("roles", roles.isEmpty() ? List.of("-") : roles).query(Integer.class).single();
    }

    public boolean markRead(UUID id, String me, Collection<String> roles) {
        int visible = db.sql("SELECT count(*) FROM notifications n WHERE n.id = :id AND " + VISIBLE).param("id", id).param("me", me)
            .param("roles", roles.isEmpty() ? List.of("-") : roles).query(Integer.class).single();
        if (visible == 0) return false;
        int already = db.sql("SELECT count(*) FROM notification_reads WHERE notification_id = :id AND username = :me").param("id", id).param("me", me).query(Integer.class).single();
        if (already == 0) db.sql("INSERT INTO notification_reads(notification_id, username, read_at) VALUES (:id,:me,:t)").param("id", id).param("me", me).param("t", System.currentTimeMillis()).update();
        return true;
    }

    public int markAllRead(String me, Collection<String> roles) {
        List<Item> unread = list(me, roles, true, 500);
        for (Item i : unread) markRead(i.id(), me, roles);
        return unread.size();
    }

    public Map<String, Boolean> prefs(String me) {
        Map<String, Boolean> m = new TreeMap<>();
        db.sql("SELECT type, muted FROM notification_prefs WHERE username = :me").param("me", me).query((rs, i) -> { m.put(rs.getString(1), rs.getBoolean(2)); return 0; }).list();
        return m;
    }

    public void setPref(String me, String type, boolean muted) {
        db.sql("DELETE FROM notification_prefs WHERE username = :me AND type = :t").param("me", me).param("t", type).update();
        db.sql("INSERT INTO notification_prefs(username, type, muted) VALUES (:me,:t,:m)").param("me", me).param("t", type).param("m", muted).update();
    }

    public int purgeOlderThan(long cutoffMillis) {
        return db.sql("DELETE FROM notifications WHERE created_at < :c").param("c", cutoffMillis).update();
    }
}
