package com.printflow.production.platform.outbox;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Transactional outbox row: written in the same DB transaction as the business change, delivered later with retries. */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    public static final String PENDING = "PENDING", SENT = "SENT", DEAD = "DEAD";

    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false, length = 60) private String type;
    @Column(name = "aggregate_id", nullable = false) private UUID aggregateId;
    @Column(columnDefinition = "text") private String payload;
    @Column(nullable = false, length = 12) private String status = PENDING;
    @Column(nullable = false) private int attempts;
    @Column(name = "next_attempt_at", nullable = false) private Instant nextAttemptAt = Instant.now();
    @Column(name = "last_error", columnDefinition = "text") private String lastError;
    @Column(name = "dedup_key", length = 160) private String dedupKey;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "sent_at") private Instant sentAt;

    public UUID getId() { return id; }
    public String getType() { return type; }
    public void setType(String t) { type = t; }
    public UUID getAggregateId() { return aggregateId; }
    public void setAggregateId(UUID a) { aggregateId = a; }
    public String getPayload() { return payload; }
    public void setPayload(String p) { payload = p; }
    public String getStatus() { return status; }
    public void setStatus(String s) { status = s; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int a) { attempts = a; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public void setNextAttemptAt(Instant t) { nextAttemptAt = t; }
    public String getLastError() { return lastError; }
    public void setLastError(String e) { lastError = e; }
    public String getDedupKey() { return dedupKey; }
    public void setDedupKey(String k) { dedupKey = k; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant t) { sentAt = t; }
}
