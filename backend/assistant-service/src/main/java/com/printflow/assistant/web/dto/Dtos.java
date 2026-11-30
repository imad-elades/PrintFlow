package com.printflow.assistant.web.dto;

import com.printflow.assistant.domain.LlmProvider;
import com.printflow.assistant.domain.ProviderKind;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;

public final class Dtos {
    private Dtos() {}

    /** apiKey is write-only: empty/absent on update keeps the stored key. */
    public record ProviderRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull ProviderKind kind,
        @NotBlank @Size(max = 300) @Pattern(regexp = "^https?://.+", message = "must start with http:// or https://") String baseUrl,
        @NotBlank @Size(max = 120) String model,
        @Size(max = 500) String apiKey,
        Boolean enabled,
        @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
        @Min(16) @Max(8000) Integer maxTokens) {}

    public record ProviderDto(UUID id, String name, ProviderKind kind, String baseUrl, String model, boolean hasKey, String keyHint,
                              boolean enabled, boolean isDefault, double temperature, int maxTokens, String createdBy) {
        public static ProviderDto of(LlmProvider p) {
            return new ProviderDto(p.getId(), p.getName(), p.getKind(), p.getBaseUrl(), p.getModel(), p.getApiKeyEnc() != null, p.getKeyHint(),
                p.isEnabled(), p.isDefault(), p.getTemperature(), p.getMaxTokens(), p.getCreatedBy());
        }
    }

    public record TurnDto(@NotBlank @Pattern(regexp = "user|assistant") String role, @NotBlank @Size(max = 4000) String content) {}

    public record ChatRequest(@NotBlank @Size(max = 2000) String message, @Size(max = 12) List<@jakarta.validation.Valid TurnDto> history, @Size(max = 80) String screen) {}

    public record ChatResponse(String answer, String provider, String model, List<String> sources, long latencyMs) {}

    public record TestResult(boolean ok, String message, long latencyMs) {}

    public record Status(boolean configured, String provider, String model) {}

    public record Preset(String id, String label, ProviderKind kind, String baseUrl, String model, boolean local, boolean needsKey) {}
}
