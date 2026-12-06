package com.printflow.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Edge rules: public paths, protected API, the signed provider callbacks stay reachable. */
@SpringBootTest
@AutoConfigureWebTestClient
@ActiveProfiles("test")
class GatewayEdgeTest {
    @Autowired WebTestClient web;

    @Test void apiNeedsAToken() {
        web.get().uri("/api/orders").exchange().expectStatus().isUnauthorized();
        web.get().uri("/api/admin/users").exchange().expectStatus().isUnauthorized();
        web.get().uri("/api/payments").exchange().expectStatus().isUnauthorized();
    }

    @Test void healthIsPublic() {
        web.get().uri("/actuator/health").exchange().expectStatus().is2xxSuccessful();
    }

    @Test void providerCallbacksAreNotBlockedByTheGateway() {
        // permitAll at the edge: the payment service checks the signature. Without a running payment service the answer is a gateway error, never 401.
        web.post().uri("/api/payments/webhook").exchange().expectStatus().value(s -> org.junit.jupiter.api.Assertions.assertNotEquals(401, (int) s));
    }

    @Test void metricsAreNotPublic() {
        web.get().uri("/actuator/prometheus").exchange().expectStatus().isUnauthorized();
        web.get().uri("/actuator/metrics").exchange().expectStatus().isUnauthorized();
        web.get().uri("/actuator/env").exchange().expectStatus().value(c -> org.junit.jupiter.api.Assertions.assertTrue(c == 401 || c == 404));
    }

    @Test void spaRoutesServeTheApp() {
        web.get().uri("/").exchange()
            .expectStatus().isOk()
            .expectHeader().exists("Content-Security-Policy")
            .expectHeader().value("Content-Security-Policy", v -> {
                org.junit.jupiter.api.Assertions.assertTrue(v.contains("worker-src 'self' blob:"));
                org.junit.jupiter.api.Assertions.assertFalse(v.contains("script-src 'self' 'unsafe-inline'"));
            })
            .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
            .expectHeader().valueEquals("X-Frame-Options", "SAMEORIGIN")
            .expectHeader().valueEquals("Referrer-Policy", "strict-origin-when-cross-origin");
    }
}
