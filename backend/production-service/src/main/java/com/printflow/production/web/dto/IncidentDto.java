package com.printflow.production.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.production.domain.*;
import jakarta.validation.constraints.*;

public record IncidentDto(UUID id, UUID productionOrderId, UUID operationId, String reportedBy, IncidentSeverity severity, String description, Instant createdAt, Instant updatedAt) {
    public static IncidentDto from(Incident e) { return new IncidentDto(e.getId(), e.getProductionOrderId(), e.getOperationId(), e.getReportedBy(), e.getSeverity(), e.getDescription(), e.getCreatedAt(), e.getUpdatedAt()); }
}
