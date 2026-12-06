package com.printflow.communication;

import static com.printflow.communication.Db.m;

import com.fasterxml.jackson.databind.JsonNode;
import com.printflow.communication.security.BearerRelayClient;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Who can be messaged / assigned. Filled by each staff member's first call and (for admins) by a sync with the user management API. */
@RestController
@RequestMapping("/api/comm/directory")
public class Directory {
    private final Db db; private final BearerRelayClient http; private final String customerUrl;
    public Directory(Db db, BearerRelayClient http, @Value("${printflow.services.customer}") String customerUrl) { this.db = db; this.http = http; this.customerUrl = customerUrl; }

    /** Records the caller (upsert). Called from every endpoint that needs identity. */
    public void touch() {
        String me = Staff.me(); long now = System.currentTimeMillis();
        int n = db.exec("UPDATE directory_users SET last_seen = :t, roles = :r WHERE username = :u", m("t", now, "r", Staff.rolesCsv(), "u", me));
        if (n == 0) db.exec("INSERT INTO directory_users(username, display_name, roles, last_seen) VALUES (:u,:d,:r,:t)", m("u", me, "d", me, "r", Staff.rolesCsv(), "t", now));
    }

    public boolean exists(String username) { return db.count("SELECT count(*) FROM directory_users WHERE username = :u", m("u", username)) > 0; }

    @GetMapping @PreAuthorize(Staff.EMP)
    public List<Map<String, Object>> list() {
        touch();
        return db.list("SELECT username, display_name, roles FROM directory_users ORDER BY username", m());
    }

    @PostMapping("/sync") @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public Map<String, Object> sync() {
        touch();
        JsonNode users = http.get(customerUrl, "/api/admin/users", JsonNode.class);
        int n = 0;
        if (users != null) for (JsonNode u : users) {
            if (!u.path("enabled").asBoolean(true)) continue;
            List<String> roles = new ArrayList<>(); for (JsonNode r : u.path("roles")) roles.add(r.asText().replace("ROLE_", ""));
            if (roles.isEmpty() || (roles.size() == 1 && roles.contains("CUSTOMER"))) continue;
            String name = (u.path("firstName").asText("") + " " + u.path("lastName").asText("")).trim();
            String username = u.path("username").asText(); if (username.isBlank()) continue;
            String csv = String.join(",", roles);
            int upd = db.exec("UPDATE directory_users SET display_name = :d, roles = :r WHERE username = :u", m("d", name.isBlank() ? username : name, "r", csv, "u", username));
            if (upd == 0) db.exec("INSERT INTO directory_users(username, display_name, roles, last_seen) VALUES (:u,:d,:r,0)", m("u", username, "d", name.isBlank() ? username : name, "r", csv));
            n++;
        }
        return m("synced", n);
    }
}
