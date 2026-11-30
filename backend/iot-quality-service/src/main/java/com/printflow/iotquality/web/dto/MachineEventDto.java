package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record MachineEventDto(UUID id, UUID machineId, Instant occurredAt, EventType type, EventSeverity severity, String message, Instant createdAt, Instant updatedAt) {
    public static MachineEventDto from(MachineEvent e) { return new MachineEventDto(e.getId(), e.getMachineId(), e.getOccurredAt(), e.getType(), e.getSeverity(), e.getMessage(), e.getCreatedAt(), e.getUpdatedAt()); }
}
