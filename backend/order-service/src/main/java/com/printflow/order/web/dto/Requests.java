package com.printflow.order.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class Requests {
    private Requests() {}

    public record Line(@NotNull UUID productVariantId, @NotNull @Positive Integer quantity, UUID artworkVersionId, @Size(max = 4000) String customizationNotes) {}
    public record CreateQuote(@NotNull UUID customerId, LocalDate validUntil, String notes, @NotEmpty List<@Valid Line> lines) {}
    public record CreateOrder(@NotNull UUID customerId, LocalDate requiredDate, String notes, @NotEmpty List<@Valid Line> items) {}
    public record CreateMyOrder(LocalDate requiredDate, @Size(max = 2000) String notes, @NotEmpty @Size(max = 50) List<@Valid Line> items) {}
    public record Transition(@NotBlank String toStatus, String comment) {}
}
