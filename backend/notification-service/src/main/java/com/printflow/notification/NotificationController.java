package com.printflow.notification;

import com.printflow.notification.security.CurrentUser;
import com.printflow.notification.web.error.BadRequestException;
import com.printflow.notification.web.error.NotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    public static final Set<String> SEVERITIES = Set.of("INFO", "SUCCESS", "WARNING", "CRITICAL");
    private static final String PUBLISH = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_SALES','ROLE_MAINTENANCE','ROLE_SERVICE')";
    private static final Set<String> KNOWN_ROLES = Set.of("ADMIN", "MANAGER", "SALES", "PRODUCTION_MANAGER", "OPERATOR", "WAREHOUSE", "QUALITY", "MAINTENANCE");

    public record Publish(String recipientUser, String recipientRole, @NotBlank @Size(max = 60) String type, String severity,
                          @NotBlank @Size(max = 200) String title, @Size(max = 1000) String body, @Size(max = 300) String link,
                          @Size(max = 200) String dedupKey, @Size(max = 60) String source) {}
    public record PrefBody(boolean muted) {}

    private final NotificationStore store;
    public NotificationController(NotificationStore store) { this.store = store; }

    private static Set<String> myRoles() {
        return CurrentUser.roles().stream().map(r -> r.startsWith("ROLE_") ? r.substring(5) : r).collect(Collectors.toSet());
    }

    @GetMapping @PreAuthorize("isAuthenticated()")
    public Map<String, Object> list(@RequestParam(defaultValue = "false") boolean unread, @RequestParam(defaultValue = "30") int limit) {
        int lim = Math.max(1, Math.min(limit, 200));
        List<NotificationStore.Item> items = store.list(CurrentUser.username(), myRoles(), unread, lim);
        return Map.of("items", items, "unread", store.unread(CurrentUser.username(), myRoles()));
    }

    @GetMapping("/unread-count") @PreAuthorize("isAuthenticated()")
    public Map<String, Integer> unreadCount() { return Map.of("unread", store.unread(CurrentUser.username(), myRoles())); }

    @PostMapping("/{id}/read") @PreAuthorize("isAuthenticated()")
    public Map<String, Boolean> read(@PathVariable UUID id) {
        if (!store.markRead(id, CurrentUser.username(), myRoles())) throw new NotFoundException("Notification not found");
        return Map.of("read", true);
    }

    @PostMapping("/read-all") @PreAuthorize("isAuthenticated()")
    public Map<String, Integer> readAll() { return Map.of("marked", store.markAllRead(CurrentUser.username(), myRoles())); }

    @GetMapping("/preferences") @PreAuthorize("isAuthenticated()")
    public Map<String, Boolean> prefs() { return store.prefs(CurrentUser.username()); }

    @PutMapping("/preferences/{type}") @PreAuthorize("isAuthenticated()")
    public Map<String, Boolean> setPref(@PathVariable String type, @RequestBody PrefBody b) {
        if (type.length() > 60) throw new BadRequestException("Unknown type");
        store.setPref(CurrentUser.username(), type, b.muted());
        return store.prefs(CurrentUser.username());
    }

    /** Publish a notification to one user or to everyone holding a role. Used by the other services and by staff screens. */
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(PUBLISH)
    public Map<String, Object> publish(@Valid @RequestBody Publish p) {
        boolean hasUser = p.recipientUser() != null && !p.recipientUser().isBlank();
        boolean hasRole = p.recipientRole() != null && !p.recipientRole().isBlank();
        if (hasUser == hasRole) throw new BadRequestException("Give exactly one of recipientUser or recipientRole");
        if (hasRole && !KNOWN_ROLES.contains(p.recipientRole())) throw new BadRequestException("Unknown role " + p.recipientRole());
        String sev = p.severity() == null ? "INFO" : p.severity().toUpperCase();
        if (!SEVERITIES.contains(sev)) throw new BadRequestException("Severity must be one of " + SEVERITIES);
        if (p.link() != null && !p.link().startsWith("/")) throw new BadRequestException("link must be an in-app path starting with /");
        boolean created = store.publish(hasUser ? p.recipientUser() : null, hasRole ? p.recipientRole() : null, p.type(), sev, p.title(), p.body(), p.link(),
            p.source() == null ? CurrentUser.username() : p.source(), p.dedupKey());
        return Map.of("created", created);
    }
}
