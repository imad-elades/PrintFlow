package com.printflow.gateway;

import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/** Edge protections of the gateway: correlation id, per-client rate limit (429), JSON fallback when a service circuit is open (503). */
public class EdgeResilience {

    @Component
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class CorrelationAndRateLimit implements WebFilter {
        private static final Pattern SANE = Pattern.compile("[A-Za-z0-9\\-_.]{8,64}");
        private static final class Bucket { double tokens; long last = System.nanoTime(); }
        private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
        private final int perMinute;

        public CorrelationAndRateLimit(@Value("${printflow.rate-limit.requests-per-minute:600}") int perMinute) { this.perMinute = perMinute; }

        @Override
        public Mono<Void> filter(ServerWebExchange ex, WebFilterChain chain) {
            String id = ex.getRequest().getHeaders().getFirst("X-Correlation-Id");
            final String cid = (id != null && SANE.matcher(id).matches()) ? id : UUID.randomUUID().toString();
            ServerWebExchange mutated = ex.mutate().request(r -> r.header("X-Correlation-Id", cid)).build();
            mutated.getResponse().getHeaders().set("X-Correlation-Id", cid);
            if (ex.getRequest().getPath().value().startsWith("/api/") && !allow(clientKey(ex))) {
                mutated.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                mutated.getResponse().getHeaders().set("Retry-After", "5");
                mutated.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
                byte[] b = ("{\"status\":429,\"title\":\"Too Many Requests\",\"detail\":\"Rate limit exceeded, retry shortly\",\"correlationId\":\"" + cid + "\"}").getBytes();
                return mutated.getResponse().writeWith(Mono.just(mutated.getResponse().bufferFactory().wrap(b)));
            }
            return chain.filter(mutated);
        }

        private static String clientKey(ServerWebExchange ex) {
            String auth = ex.getRequest().getHeaders().getFirst("Authorization");
            if (auth != null && auth.length() > 20) return "t:" + auth.substring(auth.length() - 24);
            var a = ex.getRequest().getRemoteAddress();
            return "ip:" + (a == null ? "?" : a.getAddress().getHostAddress());
        }

        /** Token bucket: capacity = one minute of traffic, refilled continuously. */
        boolean allow(String key) {
            if (buckets.size() > 20000) buckets.clear();   // memory guard
            Bucket b = buckets.computeIfAbsent(key, k -> { Bucket nb = new Bucket(); nb.tokens = perMinute; return nb; });
            synchronized (b) {
                long now = System.nanoTime();
                b.tokens = Math.min(perMinute, b.tokens + (now - b.last) / 1e9 * (perMinute / 60.0));
                b.last = now;
                if (b.tokens < 1) return false;
                b.tokens -= 1;
                return true;
            }
        }
    }

    @RestController
    public static class Fallback {
        @RequestMapping("/fallback/{service}")
        public Mono<org.springframework.http.ResponseEntity<Map<String, Object>>> down(@org.springframework.web.bind.annotation.PathVariable String service) {
            return Mono.just(org.springframework.http.ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("Retry-After", "10")
                .body(Map.of("status", 503, "title", "Service Unavailable",
                    "detail", service + " is temporarily unavailable. Your data is safe; retry in a few seconds.", "service", service)));
        }
    }
}
