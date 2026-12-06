package com.printflow.customer.web;

import com.printflow.customer.domain.Customer;
import com.printflow.customer.domain.CustomerType;
import com.printflow.customer.repository.CustomerRepository;
import com.printflow.customer.security.ServiceTokenProvider;
import com.printflow.customer.web.error.BadRequestException;
import com.printflow.customer.web.error.RemoteServiceException;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Public self-registration of a customer account (no token). Creates the Keycloak user with ROLE_CUSTOMER only
 * (never another role), asks Keycloak to send the e-mail verification, and creates the linked customer record.
 * Protections: strict validation, password policy identical to the realm, honeypot field, per-IP rate limit.
 * The answer is the same whether or not the e-mail already exists (no account enumeration).
 */
@RestController
@RequestMapping("/api/public")
public class PublicRegistrationController {
    private static final Logger log = LoggerFactory.getLogger(PublicRegistrationController.class);
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern NAME = Pattern.compile("^[\\p{L}][\\p{L} .'-]{0,59}$");
    private static final Pattern PHONE = Pattern.compile("^[+0-9 ().-]{6,20}$");
    private static final Pattern ICE = Pattern.compile("^[0-9]{15}$");
    static final int MAX_PER_HOUR = 5;

    private final ServiceTokenProvider tokens;
    private final CustomerRepository customers;
    private final String base;
    private final String redirectUri;
    private final RestClient http = RestClient.create();
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final SecureRandom rnd = new SecureRandom();

    public PublicRegistrationController(ServiceTokenProvider tokens, CustomerRepository customers,
                                        String adminUrl, String realm) {
        this(tokens, customers, adminUrl, realm, "http://localhost:8080");
    }

    @Autowired
    public PublicRegistrationController(ServiceTokenProvider tokens, CustomerRepository customers,
                                        @Value("${printflow.keycloak.admin-url:http://localhost:9080}") String adminUrl,
                                        @Value("${printflow.keycloak.realm:PRINTFLOW}") String realm,
                                        @Value("${printflow.public-base-url:http://localhost:8080}") String publicBaseUrl) {
        this.tokens = tokens; this.customers = customers;
        this.base = adminUrl.replaceAll("/+$", "") + "/admin/realms/" + realm;
        this.redirectUri = (publicBaseUrl == null || publicBaseUrl.isBlank() ? "http://localhost:8080" : publicBaseUrl).replaceAll("/+$", "") + "/login";
    }

    public record Register(String firstName, String lastName, String email, String phone, String accountType,
                           String companyName, String ice, String password, Boolean acceptTerms, String website) {}

    /** Same rules as the Keycloak realm policy: 12+ chars, digit, lower, upper, special, not the e-mail name. */
    static String passwordProblem(String pw, String email) {
        if (pw == null || pw.length() < 12) return "Le mot de passe doit contenir au moins 12 caractères";
        if (pw.length() > 128) return "Mot de passe trop long";
        if (!pw.matches(".*\\d.*")) return "Le mot de passe doit contenir un chiffre";
        if (!pw.matches(".*\\p{Lu}.*")) return "Le mot de passe doit contenir une majuscule";
        if (!pw.matches(".*\\p{Ll}.*")) return "Le mot de passe doit contenir une minuscule";
        if (!pw.matches(".*[^\\p{L}\\d].*")) return "Le mot de passe doit contenir un caractère spécial";
        String local = email.substring(0, email.indexOf('@')).toLowerCase();
        if (local.length() >= 3 && pw.toLowerCase().contains(local)) return "Le mot de passe ne doit pas contenir votre adresse e-mail";
        return null;
    }

    private boolean limited(String ip) {
        long now = System.currentTimeMillis(); Deque<Long> q = hits.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (q) { while (!q.isEmpty() && now - q.peekFirst() > 3_600_000L) q.pollFirst(); if (q.size() >= MAX_PER_HOUR) return true; q.addLast(now); return false; }
    }

    private String bearer() {
        String t = tokens.token();
        if (t == null) throw new RemoteServiceException("Inscription momentanément indisponible", new IllegalStateException());
        return "Bearer " + t;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @SuppressWarnings("unchecked")
    public Map<String, Object> register(@RequestBody Register r, HttpServletRequest req) {
        if (r == null) throw new BadRequestException("Formulaire vide");
        if (r.website() != null && !r.website().isBlank()) return ok();             // honeypot: bots fill hidden fields, answer like a success
        String xff = req.getHeader("X-Forwarded-For");
        String ip = xff != null && !xff.isBlank() ? xff.substring(xff.lastIndexOf(',') + 1).trim() : req.getRemoteAddr();   // last hop = added by our gateway
        if (limited(ip)) throw new BadRequestException("Trop de tentatives. Réessayez dans une heure.");
        String first = r.firstName() == null ? "" : r.firstName().trim(), last = r.lastName() == null ? "" : r.lastName().trim();
        String email = r.email() == null ? "" : r.email().trim().toLowerCase();
        if (!NAME.matcher(first).matches()) throw new BadRequestException("Prénom invalide");
        if (!NAME.matcher(last).matches()) throw new BadRequestException("Nom invalide");
        if (!EMAIL.matcher(email).matches() || email.length() > 120) throw new BadRequestException("Adresse e-mail invalide");
        String phone = r.phone() == null ? "" : r.phone().trim();
        if (!phone.isEmpty() && !PHONE.matcher(phone).matches()) throw new BadRequestException("Numéro de téléphone invalide");
        boolean business = "BUSINESS".equalsIgnoreCase(r.accountType());
        String company = r.companyName() == null ? "" : r.companyName().trim();
        String ice = r.ice() == null ? "" : r.ice().trim();
        if (business) { if (company.length() < 2 || company.length() > 100) throw new BadRequestException("Nom de l'entreprise requis");
            if (!ice.isEmpty() && !ICE.matcher(ice).matches()) throw new BadRequestException("L'ICE comporte 15 chiffres"); }
        String pwProblem = passwordProblem(r.password(), email); if (pwProblem != null) throw new BadRequestException(pwProblem);
        if (!Boolean.TRUE.equals(r.acceptTerms())) throw new BadRequestException("Vous devez accepter les conditions d'utilisation");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", email); body.put("email", email); body.put("firstName", first); body.put("lastName", last);
        body.put("enabled", true); body.put("emailVerified", false); body.put("requiredActions", List.of("VERIFY_EMAIL"));
        body.put("credentials", List.of(Map.of("type", "password", "value", r.password(), "temporary", false)));
        String id;
        try {
            var resp = http.post().uri(base + "/users").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
            String loc = resp.getHeaders().getFirst("Location");
            if (loc == null) throw new RemoteServiceException("Inscription momentanément indisponible", new IllegalStateException());
            id = loc.substring(loc.lastIndexOf('/') + 1);
        } catch (HttpClientErrorException.Conflict e) { return ok();                                  // already registered: same answer
        } catch (HttpClientErrorException e) { throw new RemoteServiceException("Inscription refusée (" + e.getStatusCode().value() + ")", e);
        } catch (RemoteServiceException e) { throw e;
        } catch (RuntimeException e) { throw new RemoteServiceException("Inscription momentanément indisponible", e); }
        try {
            Map<String, Object> role = http.get().uri(base + "/roles/ROLE_CUSTOMER").header("Authorization", bearer()).retrieve().body(Map.class);
            http.post().uri(base + "/users/" + id + "/role-mappings/realm").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .body(List.of(Map.of("id", role.get("id"), "name", "ROLE_CUSTOMER"))).retrieve().toBodilessEntity();
            if (customers.findFirstByEmailIgnoreCase(email).isEmpty()) {
                Customer c = new Customer(); c.setCustomerCode("C-W" + String.format("%07d", rnd.nextInt(10_000_000)));
                c.setType(business ? CustomerType.BUSINESS : CustomerType.INDIVIDUAL); c.setDisplayName(business ? company : first + " " + last);
                c.setEmail(email); c.setPhone(phone.isEmpty() ? null : phone); c.setIce(business && !ice.isEmpty() ? ice : null); c.setActive(true);
                customers.save(c);
            }
        } catch (RuntimeException e) {
            try { http.delete().uri(base + "/users/" + id).header("Authorization", bearer()).retrieve().toBodilessEntity(); } catch (RuntimeException ignore) { }
            throw new RemoteServiceException("Inscription momentanément indisponible", e);
        }
        String actionEmailUri = UriComponentsBuilder.fromHttpUrl(base + "/users/" + id + "/execute-actions-email")
            .queryParam("client_id", "printflow-web")
            .queryParam("redirect_uri", redirectUri)
            .queryParam("lifespan", 172800)
            .toUriString();
        try { http.put().uri(actionEmailUri).header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON).body(List.of("VERIFY_EMAIL")).retrieve().toBodilessEntity(); }
        catch (RuntimeException ex) { log.warn("Failed to send verification email via Keycloak for user {}: {}", id, ex.getMessage()); }
        return ok();
    }

    private Map<String, Object> ok() { return Map.of("status", "ACCEPTED", "message", "Si cette adresse est valide, votre compte est créé : un e-mail de confirmation vient d'être envoyé. Si vous aviez déjà un compte, connectez-vous."); }
}
