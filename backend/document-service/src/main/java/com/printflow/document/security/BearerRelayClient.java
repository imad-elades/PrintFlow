package com.printflow.document.security;

import com.printflow.document.platform.CorrelationIdFilter;
import com.printflow.document.web.error.*;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Calls another PrintFlow service. Resilience built in:
 *  - hard connect/read timeouts (no thread is ever blocked forever),
 *  - one circuit breaker per downstream base URL (fails fast while a service is down, probes again after a pause),
 *  - bounded retry with exponential backoff, only for transient failures (I/O, 502/503/504/429), never for 4xx,
 *  - the caller's bearer token is relayed; background jobs (outbox) fall back to a Keycloak service-account token,
 *  - the correlation id is propagated so one request can be followed across services.
 * POST retries are safe because every remote POST used here is idempotent by design (see docs/architecture/resilience.md).
 */
@Component
public class BearerRelayClient {
    private static final Logger log = LoggerFactory.getLogger(BearerRelayClient.class);

    /** Marker for failures worth retrying and counting against the breaker. */
    static final class TransientRemoteException extends RuntimeException {
        TransientRemoteException(String m, Throwable c) { super(m, c); }
    }

    private final RestClient http;
    private final ServiceTokenProvider serviceTokens;
    private final CircuitBreakerRegistry breakers;
    private final Retry retry;
    private final Map<String, CircuitBreaker> byHost = new ConcurrentHashMap<>();

    public BearerRelayClient(ServiceTokenProvider serviceTokens, MeterRegistry meters,
                             @Value("${printflow.http.connect-timeout-ms:2000}") int connectMs,
                             @Value("${printflow.http.read-timeout-ms:6000}") int readMs,
                             @Value("${printflow.http.retry-attempts:3}") int attempts) {
        this.serviceTokens = serviceTokens;
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectMs)).build());
        f.setReadTimeout(Duration.ofMillis(readMs));
        this.http = RestClient.builder().requestFactory(f).build();
        CircuitBreakerConfig cb = CircuitBreakerConfig.custom()
            .slidingWindowSize(10).minimumNumberOfCalls(5).failureRateThreshold(50f)
            .waitDurationInOpenState(Duration.ofSeconds(10)).permittedNumberOfCallsInHalfOpenState(2)
            .recordExceptions(TransientRemoteException.class).build();
        this.breakers = CircuitBreakerRegistry.of(cb);
        this.retry = Retry.of("remote", RetryConfig.custom().maxAttempts(attempts)
            .intervalFunction(n -> Math.min(150L * (1L << (n - 1)), 2000L))
            .retryExceptions(TransientRemoteException.class).build());
        io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(breakers).bindTo(meters);
    }

    private CircuitBreaker breaker(String baseUrl) { return byHost.computeIfAbsent(baseUrl, breakers::circuitBreaker); }

    public Map<String, String> breakerStates() {
        Map<String, String> m = new java.util.TreeMap<>();
        byHost.forEach((k, v) -> m.put(k, v.getState().name()));
        return m;
    }

    private static final ThreadLocal<Boolean> SYSTEM = new ThreadLocal<>();

    /** Runs a block as the service account (outbox handlers): never relays an end user's token. */
    public static void asSystem(Runnable r) {
        Boolean prev = SYSTEM.get();
        SYSTEM.set(Boolean.TRUE);
        try { r.run(); } finally { if (prev == null) SYSTEM.remove(); else SYSTEM.set(prev); }
    }

    private String bearer() {
        if (Boolean.TRUE.equals(SYSTEM.get())) return serviceTokens.token();
        String t = CurrentUser.token();
        return t != null ? t : serviceTokens.token();
    }

    private <T> T run(String baseUrl, boolean doRetry, Supplier<T> call) {
        CircuitBreaker cb = breaker(baseUrl);
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(cb, call);
        try {
            return (doRetry ? Retry.decorateSupplier(retry, guarded) : guarded).get();
        } catch (CallNotPermittedException e) {
            throw new RemoteServiceException("Service temporarily unavailable (circuit open): " + baseUrl, e);
        } catch (TransientRemoteException e) {
            throw new RemoteServiceException(e.getMessage(), e.getCause() != null ? e.getCause() : e);
        }
    }

    private RestClient.RequestHeadersSpec<?> headers(RestClient.RequestHeadersSpec<?> spec) {
        String t = bearer();
        if (t != null) spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + t);
        String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (cid != null) spec.header(CorrelationIdFilter.HEADER, cid);
        return spec;
    }

    public <T> T get(String baseUrl, String path, Class<T> type, Object... vars) {
        return run(baseUrl, true, () -> {
            try {
                return headers(http.get().uri(baseUrl + path, vars)).retrieve().body(type);
            } catch (RestClientResponseException e) { throw translate(baseUrl + path, e); }
            catch (RuntimeException e) { throw new TransientRemoteException("Service unreachable: " + baseUrl, e); }
        });
    }

    public <T> T post(String baseUrl, String path, Object body, Class<T> type, Object... vars) {
        return run(baseUrl, true, () -> {
            try {
                RestClient.RequestBodySpec spec = http.post().uri(baseUrl + path, vars).contentType(MediaType.APPLICATION_JSON);
                headers(spec);
                return (body == null ? spec : spec.body(body)).retrieve().body(type);
            } catch (RestClientResponseException e) { throw translate(baseUrl + path, e); }
            catch (RuntimeException e) { throw new TransientRemoteException("Service unreachable: " + baseUrl, e); }
        });
    }

    private RuntimeException translate(String url, RestClientResponseException e) {
        int s = e.getStatusCode().value();
        if (s == 404) return new NotFoundException("Remote resource not found: " + url);
        if (s == 409) return new ConflictException("Remote conflict: " + e.getResponseBodyAsString());
        if (s == 400) return new BadRequestException("Remote validation error: " + e.getResponseBodyAsString());
        if (s == 403) return new ForbiddenException("Not allowed to read this record: " + url);
        if (s == 401) return new RemoteServiceException("Remote call refused (" + s + "): " + url, e);
        if (s == 429 || s >= 500) return new TransientRemoteException("Remote call failed (" + s + "): " + url, e);
        return new RemoteServiceException("Remote call failed (" + s + "): " + url, e);
    }
}
