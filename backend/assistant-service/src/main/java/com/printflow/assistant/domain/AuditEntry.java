package com.printflow.assistant.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Table(name = "assistant_audit")
public class AuditEntry {
    @Id private UUID id = UUID.randomUUID();
    @Column(nullable = false) private String username;
    private String provider;
    @Column(nullable = false) private LocalDateTime at = LocalDateTime.now();
    @Column(name = "latency_ms") private Long latencyMs;
    @Column(nullable = false) private String status;
    @Column(name = "question_len") private Integer questionLen;
    protected AuditEntry() {}
    public AuditEntry(String username, String provider, long latencyMs, String status, int questionLen) {
        this.username = username; this.provider = provider; this.latencyMs = latencyMs; this.status = status; this.questionLen = questionLen;
    }
    public String getUsername() { return username; } public String getProvider() { return provider; }
    public LocalDateTime getAt() { return at; } public Long getLatencyMs() { return latencyMs; } public String getStatus() { return status; }
}
