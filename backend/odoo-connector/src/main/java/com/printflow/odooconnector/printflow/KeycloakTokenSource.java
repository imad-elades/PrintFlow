package com.printflow.odooconnector.printflow;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * Keycloak token for the connector, cached until 30 s before expiry (same rule as the team's ServiceTokenProvider).
 * Grant depends on {@link PrintFlowProperties.Auth#mode()}: client_credentials (service-account) or password (bot-user).
 */
@Component
public class KeycloakTokenSource implements PrintFlowTokenSource {

    private final PrintFlowProperties.Auth auth;
    private final RestClient http;
    private final Clock clock;
    private String cached;
    private Instant expiresAt = Instant.EPOCH;

    @Autowired   // two constructors: tell Spring which one to use (the other takes a fixed clock, for tests)
    public KeycloakTokenSource(PrintFlowProperties props, RestClient.Builder builder) {
        this(props, builder, Clock.systemUTC());
    }

    KeycloakTokenSource(PrintFlowProperties props, RestClient.Builder builder, Clock clock) {
        this(props.auth(), builder, clock);
    }

    KeycloakTokenSource(PrintFlowProperties.Auth auth, RestClient.Builder builder, Clock clock) {
        this.auth = auth;
        this.http = builder.build();
        this.clock = clock;
    }

    /** A second, independent source for the service account (see {@link PrintFlowProperties.Auth#asServiceAccount()}). */
    public static KeycloakTokenSource serviceAccount(PrintFlowProperties props, RestClient.Builder builder) {
        return new KeycloakTokenSource(props.auth().asServiceAccount(), builder, Clock.systemUTC());
    }

    @Override
    public synchronized String token() {
        if (cached != null && clock.instant().isBefore(expiresAt.minusSeconds(30))) {
            return cached;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", auth.effectiveClientId());
        if (auth.serviceAccount()) {
            form.add("grant_type", "client_credentials");
            form.add("client_secret", auth.clientSecret());
        } else {
            form.add("grant_type", "password");
            form.add("username", auth.username());
            form.add("password", auth.password());
        }
        Map<?, ?> answer;
        try {
            answer = http.post().uri(auth.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            throw new PrintFlowException("Cannot get a PrintFlow token (mode=" + auth.mode() + ", client=" + auth.effectiveClientId() + "): " + e.getMessage(), e);
        }
        if (answer == null || answer.get("access_token") == null) {
            throw new PrintFlowException("Keycloak answered without access_token (mode=" + auth.mode() + ")");
        }
        cached = String.valueOf(answer.get("access_token"));
        long ttl = answer.get("expires_in") instanceof Number n ? n.longValue() : 60;
        expiresAt = clock.instant().plusSeconds(ttl);
        return cached;
    }
}
