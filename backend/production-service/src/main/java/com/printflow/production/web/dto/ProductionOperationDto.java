package com.printflow.production.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.production.domain.*;
import jakarta.validation.constraints.*;

public record ProductionOperationDto(UUID id, UUID productionOrderId, Integer sequence, String name, OperationStatus status, UUID workstationId, String assignedTo, Integer plannedQuantity, Integer completedQuantity, Integer goodQuantity, Integer rejectedQuantity, Integer availableQuantity, Instant startedAt, Instant completedAt, Instant createdAt, Instant updatedAt) {
    public static ProductionOperationDto from(ProductionOperation e) { return from(e, e.getPlannedQuantity()); }
    public static ProductionOperationDto from(ProductionOperation e, Integer availableQuantity) {
        return new ProductionOperationDto(e.getId(), e.getProductionOrderId(), e.getSequence(), e.getName(), e.getStatus(), e.getWorkstationId(), e.getAssignedTo(), e.getPlannedQuantity(), e.getCompletedQuantity(), e.getGoodQuantity(), e.getRejectedQuantity(), availableQuantity, e.getStartedAt(), e.getCompletedAt(), e.getCreatedAt(), e.getUpdatedAt());
    }
}
