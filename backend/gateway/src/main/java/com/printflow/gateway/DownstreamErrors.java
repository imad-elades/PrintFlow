package com.printflow.gateway;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * A downstream service that is down, too slow or short-circuited must produce a clean 503 JSON answer
 * (with Retry-After) instead of a stack trace and a 500. The circuit breaker opens first, this maps what comes out of it.
 */
@Component
@Order(-2)
public class DownstreamErrors implements ErrorWebExceptionHandler {
    @Override
    public Mono<Void> handle(ServerWebExchange ex, Throwable t) {
        if (ex.getResponse().isCommitted() || !isDownstream(t)) return Mono.error(t);
        var res = ex.getResponse();
        res.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        res.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        res.getHeaders().set("Retry-After", "5");
        String body = "{\"status\":503,\"error\":\"Service Unavailable\",\"path\":\"" + ex.getRequest().getPath().value().replace("\"", "") +
            "\",\"detail\":\"A backend service is temporarily unavailable. The request was not processed, retry shortly.\"}";
        DataBuffer buf = res.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return res.writeWith(Mono.just(buf));
    }

    private static boolean isDownstream(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            String n = c.getClass().getName();
            if (c instanceof ConnectException || c instanceof TimeoutException || n.contains("CallNotPermitted") || n.contains("ConnectTimeout")
                || n.contains("ReadTimeout") || n.contains("AnnotatedConnectException") || n.contains("PrematureClose")
                || (c instanceof ResponseStatusException r && (r.getStatusCode().value() == 503 || r.getStatusCode().value() == 504))) return true;
            if (c.getCause() == c) break;
        }
        // Spring Cloud Gateway 4.1 raises UnsupportedOperationException (read-only headers) while turning a refused connection into a fallback forward.
        return t instanceof UnsupportedOperationException;
    }
}
