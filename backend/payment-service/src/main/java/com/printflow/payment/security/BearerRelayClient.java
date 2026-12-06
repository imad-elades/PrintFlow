package com.printflow.payment.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Minimal service-to-service GET client that relays the caller's Bearer token. Used to read the order
 * (total, status, customer) when creating a payment intent, so amounts always come from the order,
 * never from the client.
 */
@Component
public class BearerRelayClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final com.fasterxml.jackson.databind.ObjectMapper om = new com.fasterxml.jackson.databind.ObjectMapper();

    /** A transient remote failure (downstream unreachable or 5xx): mapped to a clean 502 for the caller. */
    public static class TransientRemoteException extends RuntimeException {
        public TransientRemoteException(String msg) { super(msg); }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> get(String baseUrl, String path) {
        String token = CurrentUser.tokenValue();
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10)).GET()
                .header("Accept", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> res;
        try { res = http.send(b.build(), HttpResponse.BodyHandlers.ofString()); }
        catch (Exception e) { throw new TransientRemoteException("Service injoignable (" + baseUrl + ")"); }
        if (res.statusCode() == 404) return null;
        if (res.statusCode() == 403 || res.statusCode() == 401) throw new AccessDeniedException("Accès refusé à cette ressource");
        if (res.statusCode() >= 300) throw new TransientRemoteException("Service " + baseUrl + " : HTTP " + res.statusCode());
        try { return om.readValue(res.body(), Map.class); }
        catch (Exception e) { throw new TransientRemoteException("Réponse illisible de " + baseUrl); }
    }
}
