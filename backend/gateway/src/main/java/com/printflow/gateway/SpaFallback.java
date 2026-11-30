package com.printflow.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import java.util.Map;
import org.springframework.web.reactive.function.server.RequestPredicates;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

/** Deep links of the Angular router (e.g. /orders/12) fall back to index.html. */
@Configuration
public class SpaFallback {
    /** Circuit-breaker fallback: a clean 503 problem answer instead of a stack trace when a downstream service is down. */
    @Bean
    RouterFunction<ServerResponse> circuitFallback() {
        return RouterFunctions.route(RequestPredicates.path("/fallback/{service}"), req -> ServerResponse.status(HttpStatus.SERVICE_UNAVAILABLE)
            .contentType(MediaType.APPLICATION_JSON)
            .header("Retry-After", "5")
            .bodyValue(Map.of("status", 503, "error", "Service Unavailable", "service", req.pathVariable("service"),
                "detail", "The service is temporarily unavailable; the request was not processed. Retry shortly.")));
    }

    @Bean
    RouterFunction<ServerResponse> spa() {
        ClassPathResource index = new ClassPathResource("static/index.html");
        return RouterFunctions.route(
            req -> {
                String p = req.path();
                return req.method().name().equals("GET") && !p.startsWith("/api") && !p.startsWith("/actuator") && !p.startsWith("/fallback") && !p.startsWith("/docs") && !p.contains(".");
            },
            req -> index.exists()
                ? ServerResponse.ok().contentType(MediaType.TEXT_HTML).bodyValue(index)
                : ServerResponse.notFound().build());
    }
}
