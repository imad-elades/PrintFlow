package com.printflow.gateway;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Power BI embedded analytics ("app owns data"): the browser never sees the client secret.
 *  1. Azure AD client-credentials token for the Power BI API (service principal).
 *  2. Power BI REST GenerateToken (View) for the configured report: short-lived embed token.
 * Everything comes from PBI_* environment variables. Unset = disabled: /embed-config says so and the web app shows its native dashboards.
 */
@RestController
@RequestMapping("/api/bi")
public class BiController {
    private static final List<String> ROLES = List.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_SALES", "ROLE_PRODUCTION_MANAGER", "ROLE_QUALITY");
    private final WebClient http = WebClient.create();
    private final String tenant, clientId, clientSecret, workspaceId, authority, api, embedBase;
    private final boolean rlsEnabled;
    private final Map<String, String> reports = new LinkedHashMap<>();
    private final AtomicReference<Object[]> aadCache = new AtomicReference<>(); // [token, Instant expiry]

    public BiController(@Value("${PBI_TENANT_ID:}") String tenant, @Value("${PBI_CLIENT_ID:}") String clientId,
                        @Value("${PBI_CLIENT_SECRET:}") String clientSecret, @Value("${PBI_WORKSPACE_ID:}") String workspaceId,
                        @Value("${PBI_REPORT_ID:}") String reportId, @Value("${PBI_REPORT_IDS:}") String reportIds,
                        @Value("${PBI_AUTHORITY:https://login.microsoftonline.com}") String authority,
                        @Value("${PBI_API_URL:https://api.powerbi.com}") String api,
                        @Value("${PBI_EMBED_URL:https://app.powerbi.com}") String embedBase,
                        @Value("${PBI_RLS:true}") boolean rlsEnabled) {
        this.rlsEnabled = rlsEnabled;
        this.tenant = tenant; this.clientId = clientId; this.clientSecret = clientSecret; this.workspaceId = workspaceId;
        this.authority = authority; this.api = api; this.embedBase = embedBase;
        // PBI_REPORT_ID = single report; PBI_REPORT_IDS = "operations=<guid>,quality=<guid>" (one per dashboard page).
        if (!reportId.isBlank()) reports.put("main", reportId.trim());
        for (String kv : reportIds.split(",")) { String[] p = kv.split("=", 2); if (p.length == 2 && !p[0].isBlank() && !p[1].isBlank()) reports.put(p[0].trim(), p[1].trim()); }
    }

    private boolean configured() { return !(tenant.isBlank() || clientId.isBlank() || clientSecret.isBlank() || workspaceId.isBlank() || reports.isEmpty()); }
    private List<String> missing() {
        var m = new java.util.ArrayList<String>();
        if (tenant.isBlank()) m.add("PBI_TENANT_ID"); if (clientId.isBlank()) m.add("PBI_CLIENT_ID"); if (clientSecret.isBlank()) m.add("PBI_CLIENT_SECRET");
        if (workspaceId.isBlank()) m.add("PBI_WORKSPACE_ID"); if (reports.isEmpty()) m.add("PBI_REPORT_ID");
        return m;
    }
    private static List<String> rolesOf(Authentication a) { return a == null ? List.of() : a.getAuthorities().stream().map(g -> g.getAuthority()).toList(); }
    private boolean allowed(Authentication a) { var r = rolesOf(a); return r.stream().anyMatch(ROLES::contains) || BiAccess.hasAnyBiRole(r); }
    private String embedUrl(String rid) { return embedBase + "/reportEmbed?reportId=" + rid + "&groupId=" + workspaceId; }

    /** Tells the web app whether Power BI is live. Never returns secrets. */
    @GetMapping("/embed-config")
    public Mono<ResponseEntity<Map<String, Object>>> config(Authentication auth) {
        if (!allowed(auth)) return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("enabled", configured());
        if (configured()) {
            var list = new java.util.ArrayList<Map<String, String>>();
            var roles = rolesOf(auth);
            reports.forEach((k, v) -> { if (BiAccess.mayOpen(roles, k)) list.add(Map.of("key", k, "reportId", v, "embedUrl", embedUrl(v))); });
            r.put("workspaceId", workspaceId); r.put("reports", list);
        } else { r.put("reason", "Power BI n'est pas configuré"); r.put("missing", missing()); }
        return Mono.just(ResponseEntity.ok(r));
    }

    /** Short-lived embed token for one report (key from /embed-config, default: first). */
    @GetMapping(value = "/embed-token", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Map<String, Object>>> token(Authentication auth, @org.springframework.web.bind.annotation.RequestParam(value = "report", required = false) String key) {
        if (!allowed(auth)) return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        var roles = rolesOf(auth);
        if (key != null && !key.isBlank() && !BiAccess.mayOpen(roles, key)) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        }
        if (!configured()) return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("enabled", false, "missing", missing())));
        if (key == null || key.isBlank()) key = reports.keySet().stream().filter(k -> BiAccess.mayOpen(roles, k)).findFirst().orElse(null);
        if (key == null) return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        String rid = reports.get(key);
        if (rid == null) return Mono.just(ResponseEntity.badRequest().body(Map.of("error", "unknown report")));
        final var rls = rlsEnabled ? BiAccess.rlsRoles(roles, key) : List.<String>of();
        final String user = auth.getName();
        return aadToken().flatMap(aad -> {
            if (rls.isEmpty()) return generate(aad, rid, Map.of("accessLevel", "View"));
            return datasetId(aad, rid).flatMap(ds -> generate(aad, rid, Map.of("accessLevel", "View",
                "identities", List.of(Map.of("username", user, "roles", rls, "datasets", List.of(ds))))));
            })
            .map(m -> { Map<String, Object> out = new LinkedHashMap<>();
                out.put("enabled", true); out.put("reportId", rid); out.put("embedUrl", embedUrl(rid)); out.put("token", m.get("token")); out.put("expiration", m.get("expiration"));
                return ResponseEntity.ok(out); })
            .onErrorResume(e -> Mono.just(ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("enabled", true, "error", "Power BI a refusé la demande de jeton (vérifiez le principal de service et l'accès à l'espace de travail)."))));
    }

    private Mono<Map> generate(String aad, String rid, Map<String, Object> body) {
        return http.post().uri(api + "/v1.0/myorg/groups/" + workspaceId + "/reports/" + rid + "/GenerateToken")
            .header("Authorization", "Bearer " + aad).contentType(MediaType.APPLICATION_JSON).bodyValue(body).retrieve().bodyToMono(Map.class);
    }
    private final Map<String, String> datasets = new java.util.concurrent.ConcurrentHashMap<>();
    private Mono<String> datasetId(String aad, String rid) {
        String c = datasets.get(rid); if (c != null) return Mono.just(c);
        return http.get().uri(api + "/v1.0/myorg/groups/" + workspaceId + "/reports/" + rid).header("Authorization", "Bearer " + aad)
            .retrieve().bodyToMono(Map.class).map(m -> { String d = String.valueOf(m.get("datasetId")); datasets.put(rid, d); return d; });
    }

    private Mono<String> aadToken() {
        Object[] c = aadCache.get();
        if (c != null && ((Instant) c[1]).isAfter(Instant.now().plusSeconds(120))) return Mono.just((String) c[0]);
        var form = BodyInserters.fromFormData("grant_type", "client_credentials").with("client_id", clientId)
            .with("client_secret", clientSecret).with("scope", "https://analysis.windows.net/powerbi/api/.default");
        return http.post().uri(authority + "/" + tenant + "/oauth2/v2.0/token").body(form).retrieve().bodyToMono(Map.class).map(m -> {
            long ttl = m.get("expires_in") instanceof Number n ? n.longValue() : 3000;
            aadCache.set(new Object[] { m.get("access_token"), Instant.now().plus(Duration.ofSeconds(ttl)) });
            return (String) m.get("access_token"); });
    }
}
