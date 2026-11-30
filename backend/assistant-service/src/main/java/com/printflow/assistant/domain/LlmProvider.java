package com.printflow.assistant.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Table(name = "llm_providers")
public class LlmProvider {
    @Id private UUID id = UUID.randomUUID();
    @Column(nullable = false, unique = true) private String name;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private ProviderKind kind;
    @Column(name = "base_url", nullable = false) private String baseUrl;
    @Column(nullable = false) private String model;
    @Column(name = "api_key_enc") private String apiKeyEnc;
    @Column(name = "key_hint") private String keyHint;
    @Column(nullable = false) private boolean enabled = true;
    @Column(name = "is_default", nullable = false) private boolean isDefault;
    @Column(nullable = false) private double temperature = 0.2;
    @Column(name = "max_tokens", nullable = false) private int maxTokens = 700;
    @Column(name = "created_by") private String createdBy;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt = LocalDateTime.now();
    @Version private long version;

    public UUID getId() { return id; }
    public String getName() { return name; } public void setName(String v) { name = v; }
    public ProviderKind getKind() { return kind; } public void setKind(ProviderKind v) { kind = v; }
    public String getBaseUrl() { return baseUrl; } public void setBaseUrl(String v) { baseUrl = v; }
    public String getModel() { return model; } public void setModel(String v) { model = v; }
    public String getApiKeyEnc() { return apiKeyEnc; } public void setApiKeyEnc(String v) { apiKeyEnc = v; }
    public String getKeyHint() { return keyHint; } public void setKeyHint(String v) { keyHint = v; }
    public boolean isEnabled() { return enabled; } public void setEnabled(boolean v) { enabled = v; }
    public boolean isDefault() { return isDefault; } public void setDefault(boolean v) { isDefault = v; }
    public double getTemperature() { return temperature; } public void setTemperature(double v) { temperature = v; }
    public int getMaxTokens() { return maxTokens; } public void setMaxTokens(int v) { maxTokens = v; }
    public String getCreatedBy() { return createdBy; } public void setCreatedBy(String v) { createdBy = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    @PreUpdate void touch() { updatedAt = LocalDateTime.now(); }
}
