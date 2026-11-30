package com.printflow.production.platform.outbox;

import com.printflow.production.security.BearerRelayClient;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Enqueue (inside the caller's transaction) and relay (scheduled, with exponential backoff and a dead-letter state). */
@Component
public class OutboxService implements HealthIndicator {
    private static final Logger log = LoggerFactory.getLogger(OutboxService.class);
    static final int MAX_ATTEMPTS = 12;
    private final OutboxRepository repo;
    private final org.springframework.beans.factory.ObjectProvider<OutboxHandler> provider;
    private volatile Map<String, OutboxHandler> handlers;
    private final TransactionTemplate tx;

    public OutboxService(OutboxRepository repo, org.springframework.beans.factory.ObjectProvider<OutboxHandler> provider, TransactionTemplate tx, MeterRegistry meters) {
        this.repo = repo; this.tx = tx; this.provider = provider;
        Gauge.builder("printflow.outbox.pending", repo, r -> r.countByStatus(OutboxEvent.PENDING)).register(meters);
        Gauge.builder("printflow.outbox.dead", repo, r -> r.countByStatus(OutboxEvent.DEAD)).register(meters);
    }

    /** Call inside the business transaction. A non-null dedupKey prevents queueing the same pending/sent work twice. */
    public void enqueue(String type, UUID aggregateId, String payload, String dedupKey) {
        if (dedupKey != null && repo.existsByDedupKeyAndStatusNot(dedupKey, OutboxEvent.DEAD)) return;
        OutboxEvent e = new OutboxEvent();
        e.setType(type); e.setAggregateId(aggregateId); e.setPayload(payload); e.setDedupKey(dedupKey);
        repo.save(e);
    }

    @Scheduled(fixedDelayString = "${printflow.outbox.poll-ms:3000}", initialDelayString = "${printflow.outbox.initial-delay-ms:5000}")
    public void relay() {
        try { relayOnce(); } catch (RuntimeException e) { log.warn("Outbox relay cycle failed: {}", e.getMessage()); }
    }

    public int relayOnce() {
        Integer n = tx.execute(st -> {
            int done = 0;
            for (OutboxEvent e : repo.lockDue()) {
                OutboxHandler h = handlers().get(e.getType());
                try {
                    if (h == null) throw new IllegalStateException("No handler for " + e.getType());
                    BearerRelayClient.asSystem(() -> h.handle(e.getAggregateId(), e.getPayload()));
                    e.setStatus(OutboxEvent.SENT); e.setSentAt(Instant.now()); e.setLastError(null);
                    done++;
                } catch (RuntimeException ex) {
                    e.setAttempts(e.getAttempts() + 1);
                    e.setLastError(String.valueOf(ex.getMessage()));
                    if (e.getAttempts() >= MAX_ATTEMPTS) { e.setStatus(OutboxEvent.DEAD); log.error("Outbox event {} {} is DEAD: {}", e.getType(), e.getId(), ex.getMessage()); }
                    else e.setNextAttemptAt(Instant.now().plusSeconds(Math.min(2L << Math.min(e.getAttempts(), 8), 300)));
                    log.warn("Outbox {} attempt {} failed: {}", e.getType(), e.getAttempts(), ex.getMessage());
                }
                repo.save(e);
            }
            return done;
        });
        return n == null ? 0 : n;
    }

    private Map<String, OutboxHandler> handlers() {
        if (handlers == null) handlers = provider.orderedStream().collect(Collectors.toMap(OutboxHandler::type, Function.identity()));
        return handlers;
    }

    public List<OutboxEvent> recent() { return repo.findTop50ByOrderByCreatedAtDesc(); }

    @Override
    public Health health() {
        long dead = repo.countByStatus(OutboxEvent.DEAD);
        return Health.up().withDetail("pending", repo.countByStatus(OutboxEvent.PENDING)).withDetail("dead", dead).build();
    }
}
