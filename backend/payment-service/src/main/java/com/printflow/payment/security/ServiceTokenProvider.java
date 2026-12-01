package com.printflow.payment.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Client-credentials token cache for machine-to-machine calls (no user context), e.g. Keycloak admin.
 * Inactive unless PRINTFLOW_SERVICE_CLIENT_ID/SECRET are set.
 */
@Component
public class ServiceTokenProvider {
    private final String tokenUri, clientId, clientSecret;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private String token; private Instant expiry = Instant.EPOCH;

    public ServiceTokenProvider(@Value("${KEYCLOAK_TOKEN_URI:http://localhost:9080/realms/PRINTFLOW/protocol/openid-connect/token}") String tokenUri,
            @Value("${PRINTFLOW_SERVICE_CLIENT_ID:}") String clientId,
            @Value("${PRINTFLOW_SERVICE_CLIENT_SECRET:}") String clientSecret) {
        this.tokenUri = tokenUri; this.clientId = clientId; this.clientSecret = clientSecret;
    }

    public boolean configured() { return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank(); }

    public synchronized String token() throws Exception {
        if (token != null && Instant.now().isBefore(expiry)) return token;
        String body = "grant_type=client_credentials&client_id=" + clientId + "&client_secret=" + clientSecret;
        HttpRequest req = HttpRequest.newBuilder(URI.create(tokenUri)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() >= 300) throw new IllegalStateException("Service token refused: HTTP " + res.statusCode());
        Map<?, ?> json = new com.fasterxml.jackson.databind.ObjectMapper().readValue(res.body(), Map.class);
        token = String.valueOf(json.get("access_token"));
        long ttl = json.get("expires_in") instanceof Number n ? n.longValue() : 300;
        expiry = Instant.now().plusSeconds(Math.max(30, ttl - 60));
        return token;
    }
}
