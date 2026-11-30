package com.printflow.gateway;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureWebTestClient
@ActiveProfiles("test")
class GatewayTest {
    @Autowired WebTestClient client;
    @Autowired RouteLocator routes;

    @Test void apiRequiresToken() {
        client.get().uri("/api/orders").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/stocks").exchange().expectStatus().isUnauthorized();
    }

    @Test void healthIsOpen() { client.get().uri("/actuator/health").exchange().expectStatus().isOk(); }

    @Test void spaDeepLinkFallsBackToIndex() {
        client.get().uri("/orders/42").exchange().expectStatus().isOk().expectHeader().contentTypeCompatibleWith("text/html");
    }

    @Test void allSixServicesAndDocsAreRouted() {
        var ids = routes.getRoutes().map(r -> r.getId()).collectList().block();
        assertThat(ids).contains("customer-service", "catalog-service", "order-service", "production-service", "inventory-service", "iot-quality-service", "docs-order");
    }

    @Test void tokenPassesSecurityAndReachesRouting() {
        // no backend is running in this test: a 5xx (connection refused) proves the request passed security and was routed (not 401/403/404)
        client.mutateWith(mockJwt()).get().uri("/api/customers").exchange()
            .expectStatus().value(s -> assertThat(s).isNotIn(401, 403, 404));
    }
}
