package com.printflow.production.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class Requests {
    private Requests() {}
    public record CreateProductionOrder(@NotNull UUID orderId, String orderNumber, @NotNull @Positive Integer plannedQuantity, LocalDate dueDate, String notes) {}
    public record Requirement(@NotNull UUID materialId, @NotNull @Positive BigDecimal quantity) {}
    public record Requirements(@NotEmpty List<@Valid Requirement> items) {}
    public record Assign(String assignedTo, UUID workstationId) {}
    public record Complete(@NotNull @Positive Integer completedQuantity, @NotNull @PositiveOrZero Integer goodQuantity, @NotNull @PositiveOrZero Integer rejectedQuantity) {}
    public record ReportIncident(UUID operationId, @NotNull com.printflow.production.domain.IncidentSeverity severity, @NotBlank String description) {}
}
