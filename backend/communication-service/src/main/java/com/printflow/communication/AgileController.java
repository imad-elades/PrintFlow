package com.printflow.communication;

import static com.printflow.communication.Db.m;

import com.printflow.communication.web.error.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Agile tools: boards (kanban), sprints, tasks, comments. Tasks may reference an order, a production order, a machine... */
@RestController
@RequestMapping("/api/comm/agile")
@PreAuthorize(Staff.EMP)
public class AgileController {
    static final Set<String> STATUS = new LinkedHashSet<>(List.of("TODO", "DOING", "REVIEW", "DONE"));
    static final Set<String> PRIO = new LinkedHashSet<>(List.of("LOW", "MEDIUM", "HIGH", "URGENT"));
    public record NewBoard(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description) {}
    public record NewSprint(@NotBlank @Size(max = 100) String name, @Size(max = 300) String goal, @NotBlank String startDate, @NotBlank String endDate) {}
    public record NewTask(@NotBlank @Size(max = 200) String title, @Size(max = 2000) String description, String priority, @Min(0) @Max(100) Integer points,
                          String assignee, String dueDate, UUID sprintId, String refType, String refId, String refLabel) {}
    public record Patch(String title, String description, String priority, Integer points, String assignee, String dueDate, UUID sprintId, Boolean clearSprint) {}
    public record Move(@NotBlank String status) {}
    public record Comment(@NotBlank @Size(max = 2000) String body) {}

    private final Db db; private final Directory dir; private final Notify notify;
    public AgileController(Db db, Directory dir, Notify notify) { this.db = db; this.dir = dir; this.notify = notify; }

    @GetMapping("/boards")
    public List<Map<String, Object>> boards() {
        dir.touch();
        if (db.count("SELECT count(*) FROM boards", m()) == 0) {
            try { db.exec("INSERT INTO boards(id, name, description, created_by, created_at) VALUES (:i,'Atelier','Tâches quotidiennes de l''atelier','system',:t)", m("i", UUID.randomUUID(), "t", System.currentTimeMillis())); }
            catch (org.springframework.dao.DataAccessException ignore) { }
        }
        return db.list("SELECT b.id, b.name, b.description, b.created_by, b.created_at, (SELECT count(*) FROM tasks t WHERE t.board_id = b.id) AS task_count, (SELECT count(*) FROM tasks t WHERE t.board_id = b.id AND t.status <> 'DONE') AS open_count FROM boards b ORDER BY b.created_at", m());
    }

    @PostMapping("/boards") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Staff.LEAD)
    public Map<String, Object> createBoard(@Valid @RequestBody NewBoard b) {
        UUID id = UUID.randomUUID();
        if (db.count("SELECT count(*) FROM boards WHERE lower(name) = lower(:n)", m("n", b.name().trim())) > 0) throw new ConflictException("A board with this name already exists");
        db.exec("INSERT INTO boards(id, name, description, created_by, created_at) VALUES (:i,:n,:d,:u,:t)", m("i", id, "n", b.name().trim(), "d", b.description(), "u", Staff.me(), "t", System.currentTimeMillis()));
        return db.one("SELECT * FROM boards WHERE id = :i", m("i", id)).get();
    }

    private void board(UUID id) { if (db.count("SELECT count(*) FROM boards WHERE id = :i", m("i", id)) == 0) throw new NotFoundException("Board not found"); }

    @GetMapping("/boards/{id}/sprints")
    public List<Map<String, Object>> sprints(@PathVariable UUID id) {
        board(id);
        return db.list("SELECT s.*, (SELECT count(*) FROM tasks t WHERE t.sprint_id = s.id) AS task_count, (SELECT count(*) FROM tasks t WHERE t.sprint_id = s.id AND t.status = 'DONE') AS done_count, "
            + "(SELECT coalesce(sum(points),0) FROM tasks t WHERE t.sprint_id = s.id) AS points_total, (SELECT coalesce(sum(points),0) FROM tasks t WHERE t.sprint_id = s.id AND t.status = 'DONE') AS points_done FROM sprints s WHERE s.board_id = :b ORDER BY s.start_date DESC", m("b", id));
    }

    @PostMapping("/boards/{id}/sprints") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(Staff.LEAD)
    public Map<String, Object> createSprint(@PathVariable UUID id, @Valid @RequestBody NewSprint s) {
        board(id);
        String a = Staff.date(s.startDate(), "startDate"), b = Staff.date(s.endDate(), "endDate");
        if (b.compareTo(a) < 0) throw new BadRequestException("endDate must not be before startDate");
        UUID sid = UUID.randomUUID();
        db.exec("INSERT INTO sprints(id, board_id, name, goal, start_date, end_date, status, created_at) VALUES (:i,:b,:n,:g,:s,:e,'PLANNED',:t)", m("i", sid, "b", id, "n", s.name().trim(), "g", s.goal(), "s", a, "e", b, "t", System.currentTimeMillis()));
        return db.one("SELECT * FROM sprints WHERE id = :i", m("i", sid)).get();
    }

    @PostMapping("/sprints/{id}/start") @PreAuthorize(Staff.LEAD)
    public Map<String, Object> startSprint(@PathVariable UUID id) {
        Map<String, Object> s = db.one("SELECT * FROM sprints WHERE id = :i", m("i", id)).orElseThrow(() -> new NotFoundException("Sprint not found"));
        if (!"PLANNED".equals(s.get("status"))) throw new ConflictException("Only a planned sprint can start");
        if (db.count("SELECT count(*) FROM sprints WHERE board_id = :b AND status = 'ACTIVE'", m("b", s.get("boardId") == null ? s.get("boardId") : s.get("boardId"))) > 0) throw new ConflictException("Another sprint is already active on this board");
        db.exec("UPDATE sprints SET status = 'ACTIVE' WHERE id = :i", m("i", id));
        return db.one("SELECT * FROM sprints WHERE id = :i", m("i", id)).get();
    }

    @PostMapping("/sprints/{id}/close") @PreAuthorize(Staff.LEAD)
    public Map<String, Object> closeSprint(@PathVariable UUID id) {
        Map<String, Object> s = db.one("SELECT * FROM sprints WHERE id = :i", m("i", id)).orElseThrow(() -> new NotFoundException("Sprint not found"));
        if (!"ACTIVE".equals(s.get("status"))) throw new ConflictException("Only an active sprint can be closed");
        int moved = db.exec("UPDATE tasks SET sprint_id = NULL, updated_at = :t WHERE sprint_id = :i AND status <> 'DONE'", m("t", System.currentTimeMillis(), "i", id));
        db.exec("UPDATE sprints SET status = 'CLOSED' WHERE id = :i", m("i", id));
        Map<String, Object> out = new LinkedHashMap<>(db.one("SELECT * FROM sprints WHERE id = :i", m("i", id)).get()); out.put("returnedToBacklog", moved); return out;
    }

    @GetMapping("/boards/{id}/tasks")
    public List<Map<String, Object>> tasks(@PathVariable UUID id, @RequestParam(required = false) String assignee, @RequestParam(required = false) UUID sprintId, @RequestParam(required = false) String status) {
        board(id);
        StringBuilder q = new StringBuilder("SELECT * FROM tasks WHERE board_id = :b"); Map<String, Object> p = m("b", id);
        if (assignee != null && !assignee.isBlank()) { q.append(" AND assignee = :a"); p.put("a", "me".equals(assignee) ? Staff.me() : assignee); }
        if (sprintId != null) { q.append(" AND sprint_id = :s"); p.put("s", sprintId); }
        if (status != null && !status.isBlank()) { q.append(" AND status = :st"); p.put("st", status.toUpperCase()); }
        q.append(" ORDER BY CASE priority WHEN 'URGENT' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END, created_at");
        return db.list(q.toString(), p);
    }

    @PostMapping("/boards/{id}/tasks") @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createTask(@PathVariable UUID id, @Valid @RequestBody NewTask t) {
        board(id); dir.touch();
        String prio = t.priority() == null ? "MEDIUM" : Staff.enumOf(t.priority(), PRIO, "priority");
        if (t.assignee() != null && !t.assignee().isBlank() && !dir.exists(t.assignee())) throw new BadRequestException("Unknown assignee " + t.assignee());
        if (t.sprintId() != null && db.count("SELECT count(*) FROM sprints WHERE id = :s AND board_id = :b", m("s", t.sprintId(), "b", id)) == 0) throw new BadRequestException("Sprint does not belong to this board");
        UUID tid = UUID.randomUUID(); long now = System.currentTimeMillis();
        String assignee = t.assignee() == null || t.assignee().isBlank() ? null : t.assignee();
        db.exec("INSERT INTO tasks(id, board_id, sprint_id, title, description, status, priority, points, assignee, reporter, due_date, ref_type, ref_id, ref_label, created_at, updated_at) VALUES (:i,:b,:s,:ti,:d,'TODO',:p,:pt,:a,:r,:du,:rt,:ri,:rl,:n,:n)",
            m("i", tid, "b", id, "s", t.sprintId(), "ti", t.title().trim(), "d", t.description(), "p", prio, "pt", t.points() == null ? 0 : t.points(), "a", assignee, "r", Staff.me(), "du", Staff.date(t.dueDate(), "dueDate"), "rt", t.refType(), "ri", t.refId(), "rl", t.refLabel(), "n", now));
        if (assignee != null && !assignee.equals(Staff.me())) notifyAssign(tid, assignee, t.title().trim());
        return task(tid);
    }

    private void notifyAssign(UUID tid, String to, String title) {
        notify.toUser(to, "TASK_ASSIGNED", "INFO", "Tâche assignée", Staff.me() + " vous a assigné : " + title, "/agile?t=" + tid, "task:" + tid + ":" + to);
    }

    private Map<String, Object> task(UUID id) { return db.one("SELECT * FROM tasks WHERE id = :i", m("i", id)).orElseThrow(() -> new NotFoundException("Task not found")); }

    @GetMapping("/tasks/{id}")
    public Map<String, Object> getTask(@PathVariable UUID id) {
        Map<String, Object> t = new LinkedHashMap<>(task(id));
        t.put("comments", db.list("SELECT * FROM task_comments WHERE task_id = :i ORDER BY created_at", m("i", id)));
        return t;
    }

    @PatchMapping("/tasks/{id}")
    public Map<String, Object> patch(@PathVariable UUID id, @RequestBody Patch p) {
        Map<String, Object> cur = task(id);
        List<String> set = new ArrayList<>(); Map<String, Object> a = m("i", id, "n", System.currentTimeMillis());
        if (p.title() != null) { if (p.title().isBlank()) throw new BadRequestException("title is empty"); set.add("title = :ti"); a.put("ti", p.title().trim()); }
        if (p.description() != null) { set.add("description = :d"); a.put("d", p.description()); }
        if (p.priority() != null) { set.add("priority = :p"); a.put("p", Staff.enumOf(p.priority(), PRIO, "priority")); }
        if (p.points() != null) { if (p.points() < 0 || p.points() > 100) throw new BadRequestException("points out of range"); set.add("points = :pt"); a.put("pt", p.points()); }
        if (p.dueDate() != null) { set.add("due_date = :du"); a.put("du", p.dueDate().isBlank() ? null : Staff.date(p.dueDate(), "dueDate")); }
        if (Boolean.TRUE.equals(p.clearSprint())) set.add("sprint_id = NULL");
        else if (p.sprintId() != null) {
            if (db.count("SELECT count(*) FROM sprints WHERE id = :s AND board_id = :b", m("s", p.sprintId(), "b", cur.get("boardId"))) == 0) throw new BadRequestException("Sprint does not belong to this board");
            set.add("sprint_id = :s"); a.put("s", p.sprintId());
        }
        String newAssignee = null;
        if (p.assignee() != null) {
            if (!p.assignee().isBlank() && !dir.exists(p.assignee())) throw new BadRequestException("Unknown assignee " + p.assignee());
            newAssignee = p.assignee().isBlank() ? null : p.assignee(); set.add("assignee = :as"); a.put("as", newAssignee);
        }
        if (set.isEmpty()) return cur;
        db.exec("UPDATE tasks SET " + String.join(", ", set) + ", updated_at = :n WHERE id = :i", a);
        if (newAssignee != null && !newAssignee.equals(cur.get("assignee")) && !newAssignee.equals(Staff.me())) notifyAssign(id, newAssignee, String.valueOf(cur.get("title")));
        return task(id);
    }

    @PostMapping("/tasks/{id}/move")
    public Map<String, Object> move(@PathVariable UUID id, @Valid @RequestBody Move mv) {
        Map<String, Object> cur = task(id); String st = Staff.enumOf(mv.status(), STATUS, "status"); long now = System.currentTimeMillis();
        db.exec("UPDATE tasks SET status = :s, updated_at = :n, completed_at = CASE WHEN :s = 'DONE' THEN :n ELSE NULL END WHERE id = :i", m("s", st, "n", now, "i", id));
        String rep = (String) cur.get("reporter");
        if ("DONE".equals(st) && !"DONE".equals(cur.get("status")) && rep != null && !rep.equals(Staff.me()))
            notify.toUser(rep, "TASK_DONE", "INFO", "Tâche terminée", Staff.me() + " a terminé : " + cur.get("title"), "/agile?t=" + id, "taskdone:" + id);
        return task(id);
    }

    @DeleteMapping("/tasks/{id}")
    public Map<String, Object> delete(@PathVariable UUID id) {
        Map<String, Object> cur = task(id);
        if (!Staff.isLead() && !Staff.me().equals(cur.get("reporter"))) throw new ForbiddenException("Only the reporter or a lead can delete a task");
        db.exec("DELETE FROM tasks WHERE id = :i", m("i", id)); return m("deleted", true);
    }

    @PostMapping("/tasks/{id}/comments") @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> comment(@PathVariable UUID id, @Valid @RequestBody Comment c) {
        Map<String, Object> t = task(id); dir.touch(); UUID cid = UUID.randomUUID();
        db.exec("INSERT INTO task_comments(id, task_id, author, body, created_at) VALUES (:i,:t,:a,:b,:c)", m("i", cid, "t", id, "a", Staff.me(), "b", c.body().trim(), "c", System.currentTimeMillis()));
        for (Object u : new LinkedHashSet<>(Arrays.asList(t.get("assignee"), t.get("reporter")))) if (u != null && !u.equals(Staff.me()))
            notify.toUser((String) u, "TASK_COMMENT", "INFO", "Commentaire sur « " + t.get("title") + " »", Staff.me() + " : " + c.body().trim(), "/agile?t=" + id, "taskc:" + id + ":" + u + ":" + (System.currentTimeMillis() / 300_000));
        return db.one("SELECT * FROM task_comments WHERE id = :i", m("i", cid)).get();
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String s : STATUS) out.put(s.toLowerCase(), db.count("SELECT count(*) FROM tasks WHERE status = :s", m("s", s)));
        out.put("mine", db.count("SELECT count(*) FROM tasks WHERE assignee = :u AND status <> 'DONE'", m("u", Staff.me())));
        out.put("overdue", db.count("SELECT count(*) FROM tasks WHERE status <> 'DONE' AND due_date IS NOT NULL AND due_date < :d", m("d", java.time.LocalDate.now().toString())));
        return out;
    }
}
