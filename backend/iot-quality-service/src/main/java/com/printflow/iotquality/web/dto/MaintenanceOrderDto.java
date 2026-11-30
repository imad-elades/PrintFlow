package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record MaintenanceOrderDto(UUID id, UUID machineId, String title, String description, MaintenanceStatus status, MaintenancePriority priority, String requestedBy, Instant closedAt, Instant createdAt, Instant updatedAt) {
    public static MaintenanceOrderDto from(MaintenanceOrder e) { return new MaintenanceOrderDto(e.getId(), e.getMachineId(), e.getTitle(), e.getDescription(), e.getStatus(), e.getPriority(), e.getRequestedBy(), e.getClosedAt(), e.getCreatedAt(), e.getUpdatedAt()); }
}
