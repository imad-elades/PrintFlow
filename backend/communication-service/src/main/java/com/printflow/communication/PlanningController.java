package com.printflow.communication;

import static com.printflow.communication.Db.m;

import com.fasterxml.jackson.databind.JsonNode;
import com.printflow.communication.security.BearerRelayClient;
import com.printflow.communication.web.error.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Shared planning: meetings, maintenance slots, deliveries, and production orders pulled from production-service. */
@RestController
@RequestMapping("/api/comm/planning")
@PreAuthorize(Staff.EMP)
public class PlanningController {
    static final Set<String> KINDS = new LinkedHashSet<>(List.of("MEETING", "MAINTENANCE", "DELIVERY", "PRODUCTION", "OTHER"));
    public record NewEvent(@NotBlank @Size(max = 200) String title, @Size(max = 1000) String description, String kind, @NotNull Long startAt, @NotNull Long endAt,
                           @Size(max = 120) String location, List<String> attendees, String refType, String refId) {}

    private final Db db; private final Directory dir; private final Notify notify; private final BearerRelayClient http; private final String productionUrl;
    public PlanningController(Db db, Directory dir, Notify notify, BearerRelayClient http, @Value("${printflow.services.production}") String productionUrl) {
        this.db = db; this.dir = dir; this.notify = notify; this.http = http; this.productionUrl = productionUrl;
    }

    private Map<String, Object> withAttendees(Map<String, Object> e) {
        Map<String, Object> o = new LinkedHashMap<>(e);
        o.put("attendees", db.list("SELECT username FROM plan_attendees WHERE event_id = :i ORDER BY username", m("i", e.get("id"))).stream().map(r -> r.get("username")).toList());
        return o;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) Long from, @RequestParam(required = false) Long to, @RequestParam(required = false) String kind) {
        dir.touch();
        StringBuilder q = new StringBuilder("SELECT * FROM plan_events WHERE end_at >= :f AND start_at <= :t"); Map<String, Object> p = m("f", from == null ? 0L : from, "t", to == null ? Long.MAX_VALUE : to);
        if (kind != null && !kind.isBlank()) { q.append(" AND kind = :k"); p.put("k", kind.toUpperCase()); }
        q.append(" ORDER BY start_at");
        return db.list(q.toString(), p).stream().map(this::withAttendees).toList();
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody NewEvent e) {
        dir.touch();
        if (e.endAt() < e.startAt()) throw new BadRequestException("endAt must not be before startAt");
        String kind = e.kind() == null ? "MEETING" : Staff.enumOf(e.kind(), KINDS, "kind");
        UUID id = UUID.randomUUID();
        List<String> att = new ArrayList<>(new LinkedHashSet<>(e.attendees() == null ? List.of() : e.attendees()));
        for (String u : att) if (!dir.exists(u)) throw new BadRequestException("Unknown attendee " + u);
        db.exec("INSERT INTO plan_events(id, kind, title, description, start_at, end_at, location, created_by, ref_type, ref_id, created_at) VALUES (:i,:k,:t,:d,:s,:e,:l,:u,:rt,:ri,:c)",
            m("i", id, "k", kind, "t", e.title().trim(), "d", e.description(), "s", e.startAt(), "e", e.endAt(), "l", e.location(), "u", Staff.me(), "rt", e.refType(), "ri", e.refId(), "c", System.currentTimeMillis()));
        for (String u : att) {
            db.exec("INSERT INTO plan_attendees(event_id, username) VALUES (:i,:u)", m("i", id, "u", u));
            if (!u.equals(Staff.me())) notify.toUser(u, "PLAN_INVITE", "INFO", "Invitation : " + e.title().trim(), Staff.me() + " vous invite (" + kind + ").", "/planning?e=" + id, "plan:" + id + ":" + u);
        }
        return withAttendees(db.one("SELECT * FROM plan_events WHERE id = :i", m("i", id)).get());
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable UUID id) {
        Map<String, Object> e = db.one("SELECT * FROM plan_events WHERE id = :i", m("i", id)).orElseThrow(() -> new NotFoundException("Event not found"));
        if (!Staff.me().equals(e.get("createdBy")) && !Staff.isLead()) throw new ForbiddenException("Only the creator or a lead can delete this event");
        for (Map<String, Object> a : db.list("SELECT username FROM plan_attendees WHERE event_id = :i", m("i", id)))
            if (!a.get("username").equals(Staff.me())) notify.toUser((String) a.get("username"), "PLAN_CANCEL", "WARNING", "Annulé : " + e.get("title"), Staff.me() + " a annulé l'événement.", "/planning", "plancancel:" + id + ":" + a.get("username"));
        db.exec("DELETE FROM plan_events WHERE id = :i", m("i", id)); return m("deleted", true);
    }

    /** Mirrors open production orders (by due date) into the shared planning. Idempotent: one event per production order, updated in place. */
    @PostMapping("/sync-production") @PreAuthorize(Staff.LEAD)
    public Map<String, Object> syncProduction() {
        dir.touch();
        JsonNode page = http.get(productionUrl, "/api/production-orders?size=200", JsonNode.class);
        int created = 0, updated = 0;
        if (page != null) for (JsonNode o : page.path("content")) {
            String st = o.path("status").asText();
            if ("COMPLETED".equals(st) || "CANCELLED".equals(st) || o.path("dueDate").isNull() || o.path("dueDate").isMissingNode()) continue;
            LocalDate due = LocalDate.parse(o.path("dueDate").asText());
            long start = due.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), end = due.atTime(17, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            String ref = o.path("reference").asText(), id = o.path("id").asText();
            String title = "OF " + ref + (o.path("orderNumber").isNull() ? "" : " (" + o.path("orderNumber").asText("") + ")");
            String desc = st + " - " + o.path("plannedQuantity").asInt() + " pcs";
            int n = db.exec("UPDATE plan_events SET title = :t, description = :d, start_at = :s, end_at = :e WHERE ref_type = 'PRODUCTION_ORDER' AND ref_id = :r", m("t", title, "d", desc, "s", start, "e", end, "r", id));
            if (n > 0) updated++;
            else { db.exec("INSERT INTO plan_events(id, kind, title, description, start_at, end_at, location, created_by, ref_type, ref_id, created_at) VALUES (:i,'PRODUCTION',:t,:d,:s,:e,'Atelier',:u,'PRODUCTION_ORDER',:r,:c)",
                m("i", UUID.randomUUID(), "t", title, "d", desc, "s", start, "e", end, "u", Staff.me(), "r", id, "c", System.currentTimeMillis())); created++; }
        }
        return m("created", created, "updated", updated);
    }

    @GetMapping("/mine")
    public List<Map<String, Object>> mine(@RequestParam(required = false) Long from) {
        return db.list("SELECT e.* FROM plan_events e WHERE e.end_at >= :f AND (e.created_by = :u OR EXISTS (SELECT 1 FROM plan_attendees a WHERE a.event_id = e.id AND a.username = :u)) ORDER BY e.start_at",
            m("f", from == null ? System.currentTimeMillis() : from, "u", Staff.me())).stream().map(this::withAttendees).toList();
    }
}
