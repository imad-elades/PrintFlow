package com.printflow.communication.security;

import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * OAuth2 client-credentials token of the PrintFlow service account (Keycloak client printflow-services, role ROLE_SERVICE).
 * Used when no end-user token exists: outbox retries, schedulers. Cached until 30 s before expiry. Returns null when not configured.
 */
@Component
public class ServiceTokenProvider {
    private static final Logger log = LoggerFactory.getLogger(ServiceTokenProvider.class);
    private final String tokenUri, clientId, secret;
    private final RestClient http = RestClient.create();
    private volatile String cached;
    private volatile Instant expiresAt = Instant.EPOCH;

    public ServiceTokenProvider(@Value("${printflow.security.token-uri:}") String tokenUri,
                                @Value("${printflow.security.service-client-id:printflow-services}") String clientId,
                                @Value("${printflow.security.service-client-secret:}") String secret) {
        this.tokenUri = tokenUri; this.clientId = clientId; this.secret = secret;
    }

    public synchronized String token() {
        if (secret == null || secret.isBlank() || tokenUri == null || tokenUri.isBlank()) return null;
        if (cached != null && Instant.now().isBefore(expiresAt.minusSeconds(30))) return cached;
        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials"); form.add("client_id", clientId); form.add("client_secret", secret);
            @SuppressWarnings("unchecked")
            Map<String, Object> r = http.post().uri(tokenUri).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Map.class);
            cached = String.valueOf(r.get("access_token"));
            expiresAt = Instant.now().plusSeconds(Long.parseLong(String.valueOf(r.getOrDefault("expires_in", 60))));
            return cached;
        } catch (RuntimeException e) {
            log.warn("Could not obtain a service token: {}", e.getMessage());
            return null;
        }
    }
}
