package com.printflow.iotquality.web.dto;

import com.printflow.iotquality.domain.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Requests {
    private Requests() {}
    public record DefectIn(@NotBlank String defectType, @NotNull @Positive Integer quantity, String description) {}
    public record Inspection(@NotNull UUID productionOrderId, UUID orderId, UUID operationId, @NotNull @Positive Integer inspectedQuantity,
                             @NotNull @PositiveOrZero Integer defectQuantity, @NotNull InspectionResult result, String comments, List<@Valid DefectIn> defects) {}
    public record InspectionOutcome(QualityInspectionDto inspection, boolean orderUpdated) {}
    public record TelemetryIn(@NotNull UUID machineId, Instant recordedAt, @NotNull MachineStatus status, Double temperature, Long counter, Double speed, Double cycleTimeSeconds, java.util.Map<String, Double> metrics) {}
    public record Kpis(long inspectedTotal, long defectTotal, double conformityRate, double rejectRate, java.util.Map<String, Long> machinesByStatus, long openMaintenance) {}
}
