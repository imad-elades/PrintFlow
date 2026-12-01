package com.printflow.customer.web;

import com.printflow.customer.security.ServiceTokenProvider;
import com.printflow.customer.web.error.BadRequestException;
import com.printflow.customer.web.error.NotFoundException;
import com.printflow.customer.web.error.RemoteServiceException;
import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Admin user management on top of the Keycloak Admin REST API (realm PRINTFLOW). ADMIN only.
 * The service account printflow-services needs realm-management roles view-users, query-users, manage-users, view-realm.
 * Activation / reset mails are sent by Keycloak itself (execute-actions-email) through the SMTP configured in the realm.
 */
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {
    static final Set<String> ROLES = Set.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_SALES", "ROLE_PRODUCTION_MANAGER", "ROLE_OPERATOR",
        "ROLE_WAREHOUSE", "ROLE_QUALITY", "ROLE_MAINTENANCE", "ROLE_CUSTOMER");
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9._-]{3,40}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final ServiceTokenProvider tokens;
    private final String base;
    private final RestClient http = RestClient.create();

    public UserAdminController(ServiceTokenProvider tokens,
                               @Value("${printflow.keycloak.admin-url:http://localhost:9080}") String adminUrl,
                               @Value("${printflow.keycloak.realm:PRINTFLOW}") String realm) {
        this.tokens = tokens;
        this.base = adminUrl.replaceAll("/+$", "") + "/admin/realms/" + realm;
    }

    public record CreateUser(String username, String email, String firstName, String lastName, List<String> roles) {}
    public record Roles(List<String> roles) {}
    public record Enabled(boolean enabled) {}

    private String bearer() {
        String t = tokens.token();
        if (t == null) throw new RemoteServiceException("Keycloak admin access is not configured (service account)", new IllegalStateException());
        return "Bearer " + t;
    }

    @SuppressWarnings("unchecked")
    private <T> T call(RestClient.RequestHeadersSpec<?> spec, Class<T> type) {
        try { return spec.header("Authorization", bearer()).retrieve().body(type); }
        catch (HttpClientErrorException.NotFound e) { throw new NotFoundException("Utilisateur introuvable"); }
        catch (HttpClientErrorException.Conflict e) { throw new BadRequestException("Nom d'utilisateur ou e-mail déjà utilisé"); }
        catch (HttpClientErrorException e) { throw new RemoteServiceException("Keycloak a refusé la demande (" + e.getStatusCode().value() + ")", e); }
        catch (RuntimeException e) { if (e instanceof BadRequestException || e instanceof NotFoundException || e instanceof RemoteServiceException) throw e; throw new RemoteServiceException("Keycloak injoignable", e); }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> view(Map<String, Object> u) {
        String id = String.valueOf(u.get("id"));
        List<Map<String, Object>> rm = call(http.get().uri(base + "/users/" + id + "/role-mappings/realm"), List.class);
        List<String> roles = new ArrayList<>();
        if (rm != null) for (var r : rm) { String n = String.valueOf(r.get("name")); if (ROLES.contains(n)) roles.add(n); }
        Collections.sort(roles);
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", id); o.put("username", u.get("username")); o.put("email", u.get("email"));
        o.put("firstName", u.get("firstName")); o.put("lastName", u.get("lastName"));
        o.put("enabled", Boolean.TRUE.equals(u.get("enabled"))); o.put("emailVerified", Boolean.TRUE.equals(u.get("emailVerified")));
        o.put("roles", roles);
        return o;
    }

    @GetMapping
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> list(@RequestParam(defaultValue = "") String search) {
        String s = search.length() > 60 ? search.substring(0, 60) : search;
        URI uri = org.springframework.web.util.UriComponentsBuilder.fromUriString(base + "/users").queryParam("max", 100).queryParam("search", s).build().encode().toUri();
        List<Map<String, Object>> us = call(http.get().uri(uri), List.class);
        List<Map<String, Object>> out = new ArrayList<>();
        if (us != null) for (var u : us) out.add(view(u));
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("username"))));
        return out;
    }

    private List<String> checkRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) throw new BadRequestException("Choisissez au moins un rôle");
        List<String> r = new ArrayList<>();
        for (String x : roles) { String n = x.startsWith("ROLE_") ? x : "ROLE_" + x; if (!ROLES.contains(n)) throw new BadRequestException("Rôle inconnu : " + x); if (!r.contains(n)) r.add(n); }
        return r;
    }

    @SuppressWarnings("unchecked")
    private void setRoles(String id, List<String> wanted) {
        List<Map<String, Object>> cur = call(http.get().uri(base + "/users/" + id + "/role-mappings/realm"), List.class);
        List<Map<String, Object>> toRemove = new ArrayList<>();
        if (cur != null) for (var r : cur) if (ROLES.contains(String.valueOf(r.get("name"))) && !wanted.contains(String.valueOf(r.get("name")))) toRemove.add(Map.of("id", r.get("id"), "name", r.get("name")));
        Set<String> have = new HashSet<>(); if (cur != null) for (var r : cur) have.add(String.valueOf(r.get("name")));
        List<Map<String, Object>> toAdd = new ArrayList<>();
        for (String n : wanted) if (!have.contains(n)) { Map<String, Object> role = call(http.get().uri(base + "/roles/" + n), Map.class); toAdd.add(Map.of("id", role.get("id"), "name", n)); }
        if (!toAdd.isEmpty()) call(http.post().uri(base + "/users/" + id + "/role-mappings/realm").contentType(MediaType.APPLICATION_JSON).body(toAdd), Void.class);
        if (!toRemove.isEmpty()) call(http.method(org.springframework.http.HttpMethod.DELETE).uri(base + "/users/" + id + "/role-mappings/realm").contentType(MediaType.APPLICATION_JSON).body(toRemove), Void.class);
    }

    private boolean sendActions(String id, List<String> actions) {
        try {
            call(http.put().uri(base + "/users/" + id + "/execute-actions-email?lifespan=172800").contentType(MediaType.APPLICATION_JSON).body(actions), Void.class);
            return true;
        } catch (RuntimeException e) { return false; }
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @SuppressWarnings("unchecked")
    public Map<String, Object> create(@RequestBody CreateUser r) {
        if (r == null || r.username() == null || !USERNAME.matcher(r.username()).matches()) throw new BadRequestException("Nom d'utilisateur invalide (3 à 40 caractères : lettres, chiffres, . _ -)");
        if (r.email() == null || !EMAIL.matcher(r.email()).matches()) throw new BadRequestException("E-mail invalide");
        List<String> roles = checkRoles(r.roles());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", r.username()); body.put("email", r.email()); body.put("enabled", true); body.put("emailVerified", false);
        body.put("firstName", r.firstName() == null ? "" : r.firstName()); body.put("lastName", r.lastName() == null ? "" : r.lastName());
        body.put("requiredActions", List.of("VERIFY_EMAIL", "UPDATE_PASSWORD"));
        String id;
        try {
            var resp = http.post().uri(base + "/users").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
            String loc = resp.getHeaders().getFirst("Location");
            if (loc == null) throw new RemoteServiceException("Keycloak n'a pas renvoyé l'identifiant", new IllegalStateException());
            id = loc.substring(loc.lastIndexOf('/') + 1);
        } catch (HttpClientErrorException.Conflict e) { throw new BadRequestException("Nom d'utilisateur ou e-mail déjà utilisé");
        } catch (HttpClientErrorException e) { throw new RemoteServiceException("Keycloak a refusé la demande (" + e.getStatusCode().value() + ")", e);
        } catch (RemoteServiceException e) { throw e;
        } catch (RuntimeException e) { throw new RemoteServiceException("Keycloak injoignable", e); }
        setRoles(id, roles);
        boolean sent = sendActions(id, List.of("VERIFY_EMAIL", "UPDATE_PASSWORD"));
        Map<String, Object> out = view(call(http.get().uri(base + "/users/" + id), Map.class));
        out.put("activationEmailSent", sent);
        return out;
    }

    @PutMapping("/{id}/roles")
    public Map<String, Object> roles(@PathVariable String id, @RequestBody Roles r, Authentication auth) {
        List<String> roles = checkRoles(r == null ? null : r.roles());
        Map<String, Object> u = call(http.get().uri(base + "/users/" + id), Map.class);
        if (auth != null && auth.getName().equals(u.get("username")) && !roles.contains("ROLE_ADMIN")) throw new BadRequestException("Vous ne pouvez pas retirer votre propre rôle administrateur");
        setRoles(id, roles);
        return view(u);
    }

    @PutMapping("/{id}/enabled")
    public Map<String, Object> enabled(@PathVariable String id, @RequestBody Enabled e, Authentication auth) {
        Map<String, Object> u = call(http.get().uri(base + "/users/" + id), Map.class);
        if (!e.enabled() && auth != null && auth.getName().equals(u.get("username"))) throw new BadRequestException("Vous ne pouvez pas désactiver votre propre compte");
        u.put("enabled", e.enabled());
        call(http.put().uri(base + "/users/" + id).contentType(MediaType.APPLICATION_JSON).body(u), Void.class);
        return view(u);
    }

    @PostMapping("/{id}/reset-password")
    public Map<String, Object> reset(@PathVariable String id) {
        call(http.get().uri(base + "/users/" + id), Map.class);
        return Map.of("emailSent", sendActions(id, List.of("UPDATE_PASSWORD")));
    }

    @PostMapping("/{id}/resend-activation")
    public Map<String, Object> resend(@PathVariable String id) {
        call(http.get().uri(base + "/users/" + id), Map.class);
        return Map.of("emailSent", sendActions(id, List.of("VERIFY_EMAIL", "UPDATE_PASSWORD")));
    }
}
