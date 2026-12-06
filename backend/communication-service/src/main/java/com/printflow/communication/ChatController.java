package com.printflow.communication;

import static com.printflow.communication.Db.m;

import com.printflow.communication.web.error.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Internal messaging: one public channel for all staff (#general), private groups, and direct messages. */
@RestController
@RequestMapping("/api/comm/channels")
@PreAuthorize(Staff.EMP)
public class ChatController {
    public record NewGroup(@NotBlank @Size(max = 100) String name, @Size(max = 300) String topic, List<String> members) {}
    public record NewDirect(@NotBlank String username) {}
    public record Post(@NotBlank @Size(max = 4000) String body) {}
    public record Members(List<String> usernames) {}

    private final Db db; private final Directory dir; private final Notify notify;
    public ChatController(Db db, Directory dir, Notify notify) { this.db = db; this.dir = dir; this.notify = notify; }

    private Map<String, Object> channel(UUID id) { return db.one("SELECT * FROM channels WHERE id = :i AND archived = FALSE", m("i", id)).orElseThrow(() -> new NotFoundException("Channel not found")); }
    private boolean member(UUID ch, String u) { return db.count("SELECT count(*) FROM channel_members WHERE channel_id = :c AND username = :u", m("c", ch, "u", u)) > 0; }

    private Map<String, Object> visible(UUID id) {
        Map<String, Object> c = channel(id);
        if (!"PUBLIC".equals(c.get("kind")) && !member(id, Staff.me())) throw new NotFoundException("Channel not found");
        return c;
    }

    private void ensurePublic() {
        if (db.count("SELECT count(*) FROM channels WHERE kind = 'PUBLIC'", m()) == 0) {
            try { db.exec("INSERT INTO channels(id, kind, name, topic, created_by, created_at) VALUES (:i,'PUBLIC','general','Annonces et échanges de toute l''équipe','system',:t)", m("i", UUID.randomUUID(), "t", System.currentTimeMillis())); }
            catch (org.springframework.dao.DataAccessException ignore) { /* created concurrently */ }
        }
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        dir.touch(); ensurePublic(); String me = Staff.me();
        List<Map<String, Object>> chans = db.list("SELECT c.id, c.kind, c.name, c.topic, c.created_by, c.created_at, "
            + "(SELECT max(created_at) FROM messages x WHERE x.channel_id = c.id AND x.deleted = FALSE) AS last_message_at, "
            + "(SELECT count(*) FROM messages x WHERE x.channel_id = c.id AND x.deleted = FALSE AND x.author <> :me AND x.created_at > coalesce((SELECT last_read_at FROM channel_members mm WHERE mm.channel_id = c.id AND mm.username = :me), 0)) AS unread "
            + "FROM channels c WHERE c.archived = FALSE AND (c.kind = 'PUBLIC' OR EXISTS (SELECT 1 FROM channel_members mm WHERE mm.channel_id = c.id AND mm.username = :me)) ORDER BY coalesce((SELECT max(created_at) FROM messages x WHERE x.channel_id = c.id), c.created_at) DESC", m("me", me));
        for (Map<String, Object> c : chans) {
            if ("DIRECT".equals(c.get("kind"))) {
                String other = db.list("SELECT username FROM channel_members WHERE channel_id = :c AND username <> :me", m("c", c.get("id"), "me", me)).stream().map(r -> (String) r.get("username")).findFirst().orElse(me);
                c.put("name", other); c.put("peer", other);
            }
        }
        return chans;
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createGroup(@Valid @RequestBody NewGroup g) {
        dir.touch(); String me = Staff.me(); UUID id = UUID.randomUUID();
        db.exec("INSERT INTO channels(id, kind, name, topic, created_by, created_at) VALUES (:i,'GROUP',:n,:t,:u,:c)", m("i", id, "n", g.name().trim(), "t", g.topic(), "u", me, "c", System.currentTimeMillis()));
        db.exec("INSERT INTO channel_members(channel_id, username, member_role) VALUES (:c,:u,'OWNER')", m("c", id, "u", me));
        addMembers(id, g.members() == null ? List.of() : g.members(), true);
        return channel(id);
    }

    private int addMembers(UUID id, List<String> users, boolean announce) {
        int n = 0; String me = Staff.me(); Map<String, Object> c = channel(id);
        for (String u : new LinkedHashSet<>(users)) {
            if (u == null || u.isBlank() || u.equals(me)) continue;
            if (!dir.exists(u)) throw new BadRequestException("Unknown user " + u);
            if (!member(id, u)) {
                db.exec("INSERT INTO channel_members(channel_id, username) VALUES (:c,:u)", m("c", id, "u", u)); n++;
                if (announce) notify.toUser(u, "GROUP_ADDED", "INFO", "Ajouté au groupe " + c.get("name"), me + " vous a ajouté au groupe.", "/messages?c=" + id, "grp:" + id + ":" + u);
            }
        }
        return n;
    }

    @PostMapping("/direct")
    public Map<String, Object> direct(@Valid @RequestBody NewDirect d) {
        dir.touch(); String me = Staff.me(); String other = d.username();
        if (other.equals(me)) throw new BadRequestException("Cannot message yourself");
        if (!dir.exists(other)) throw new BadRequestException("Unknown user " + other);
        String key = me.compareTo(other) < 0 ? me + "|" + other : other + "|" + me;
        Optional<Map<String, Object>> ex = db.one("SELECT * FROM channels WHERE direct_key = :k", m("k", key));
        if (ex.isPresent()) return ex.get();
        UUID id = UUID.randomUUID();
        db.exec("INSERT INTO channels(id, kind, name, direct_key, created_by, created_at) VALUES (:i,'DIRECT',:n,:k,:u,:c)", m("i", id, "n", key, "k", key, "u", me, "c", System.currentTimeMillis()));
        db.exec("INSERT INTO channel_members(channel_id, username) VALUES (:c,:u)", m("c", id, "u", me));
        db.exec("INSERT INTO channel_members(channel_id, username) VALUES (:c,:u)", m("c", id, "u", other));
        Map<String, Object> out = new LinkedHashMap<>(channel(id)); out.put("name", other); out.put("peer", other); return out;
    }

    @GetMapping("/{id}/members")
    public List<Map<String, Object>> members(@PathVariable UUID id) {
        Map<String, Object> c = visible(id);
        if ("PUBLIC".equals(c.get("kind"))) return db.list("SELECT username, display_name FROM directory_users ORDER BY username", m());
        return db.list("SELECT cm.username, cm.member_role, d.display_name FROM channel_members cm LEFT JOIN directory_users d ON d.username = cm.username WHERE cm.channel_id = :c ORDER BY cm.username", m("c", id));
    }

    @PostMapping("/{id}/members")
    public List<Map<String, Object>> addMember(@PathVariable UUID id, @RequestBody Members body) {
        Map<String, Object> c = visible(id);
        if (!"GROUP".equals(c.get("kind"))) throw new BadRequestException("Members can only be added to groups");
        requireOwner(id);
        addMembers(id, body.usernames() == null ? List.of() : body.usernames(), true);
        return members(id);
    }

    private void requireOwner(UUID id) {
        boolean owner = db.count("SELECT count(*) FROM channel_members WHERE channel_id = :c AND username = :u AND member_role = 'OWNER'", m("c", id, "u", Staff.me())) > 0;
        if (!owner && !Staff.isAdmin()) throw new ForbiddenException("Only the group owner or an admin can do this");
    }

    @DeleteMapping("/{id}/members/{username}")
    public List<Map<String, Object>> removeMember(@PathVariable UUID id, @PathVariable String username) {
        Map<String, Object> c = visible(id);
        if (!"GROUP".equals(c.get("kind"))) throw new BadRequestException("Only groups have removable members");
        if (!username.equals(Staff.me())) requireOwner(id);
        db.exec("DELETE FROM channel_members WHERE channel_id = :c AND username = :u", m("c", id, "u", username));
        if (db.count("SELECT count(*) FROM channel_members WHERE channel_id = :c", m("c", id)) == 0) db.exec("UPDATE channels SET archived = TRUE WHERE id = :c", m("c", id));
        else if (db.count("SELECT count(*) FROM channel_members WHERE channel_id = :c AND member_role = 'OWNER'", m("c", id)) == 0)
            db.exec("UPDATE channel_members SET member_role = 'OWNER' WHERE channel_id = :c AND username = (SELECT min(username) FROM channel_members WHERE channel_id = :c)", m("c", id));
        return db.count("SELECT count(*) FROM channels WHERE id = :c AND archived = FALSE", m("c", id)) == 0 ? List.of() : members(id);
    }

    @GetMapping("/{id}/messages")
    public List<Map<String, Object>> messages(@PathVariable UUID id, @RequestParam(defaultValue = "0") long after, @RequestParam(defaultValue = "100") int limit) {
        visible(id); dir.touch();
        List<Map<String, Object>> out = db.list("SELECT id, author, CASE WHEN deleted THEN '' ELSE body END AS body, created_at, deleted FROM messages WHERE channel_id = :c AND created_at > :a ORDER BY created_at ASC LIMIT " + Math.max(1, Math.min(limit, 300)), m("c", id, "a", after));
        markRead(id);
        return out;
    }

    private void markRead(UUID id) {
        long now = System.currentTimeMillis(); String me = Staff.me();
        int n = db.exec("UPDATE channel_members SET last_read_at = :t WHERE channel_id = :c AND username = :u", m("t", now, "c", id, "u", me));
        if (n == 0) db.exec("INSERT INTO channel_members(channel_id, username, last_read_at) VALUES (:c,:u,:t)", m("c", id, "u", me, "t", now));
    }

    @PostMapping("/{id}/messages") @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> post(@PathVariable UUID id, @Valid @RequestBody Post p) {
        Map<String, Object> c = visible(id); dir.touch(); String me = Staff.me();
        String body = p.body().trim(); if (body.isEmpty()) throw new BadRequestException("Empty message");
        UUID mid = UUID.randomUUID(); long now = System.currentTimeMillis();
        db.exec("INSERT INTO messages(id, channel_id, author, body, created_at) VALUES (:i,:c,:a,:b,:t)", m("i", mid, "c", id, "a", me, "b", body, "t", now));
        markRead(id);
        if (!"PUBLIC".equals(c.get("kind"))) {
            String title = "DIRECT".equals(c.get("kind")) ? "Message de " + me : me + " dans " + c.get("name");
            String preview = body.length() > 120 ? body.substring(0, 117) + "..." : body;
            for (Map<String, Object> mm : db.list("SELECT username FROM channel_members WHERE channel_id = :c AND username <> :me", m("c", id, "me", me)))
                notify.toUser((String) mm.get("username"), "MESSAGE", "INFO", title, preview, "/messages?c=" + id, "msg:" + id + ":" + mm.get("username") + ":" + (now / 300_000));
        }
        return m("id", mid, "author", me, "body", body, "createdAt", now);
    }

    @DeleteMapping("/{id}/messages/{messageId}")
    public Map<String, Object> delete(@PathVariable UUID id, @PathVariable UUID messageId) {
        visible(id);
        Map<String, Object> msg = db.one("SELECT * FROM messages WHERE id = :m AND channel_id = :c", m("m", messageId, "c", id)).orElseThrow(() -> new NotFoundException("Message not found"));
        if (!msg.get("author").equals(Staff.me()) && !Staff.isAdmin()) throw new ForbiddenException("You can only delete your own messages");
        db.exec("UPDATE messages SET deleted = TRUE WHERE id = :m", m("m", messageId));
        return m("deleted", true);
    }

    @GetMapping("/unread-total")
    public Map<String, Object> unreadTotal() {
        ensurePublic(); String me = Staff.me();
        long n = db.count("SELECT count(*) FROM messages x JOIN channels c ON c.id = x.channel_id WHERE c.archived = FALSE AND x.deleted = FALSE AND x.author <> :me AND (c.kind = 'PUBLIC' OR EXISTS (SELECT 1 FROM channel_members mm WHERE mm.channel_id = c.id AND mm.username = :me)) "
            + "AND x.created_at > coalesce((SELECT last_read_at FROM channel_members mm WHERE mm.channel_id = c.id AND mm.username = :me), 0)", m("me", me));
        return m("unread", n);
    }
}
