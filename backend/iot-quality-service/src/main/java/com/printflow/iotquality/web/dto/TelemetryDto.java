package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record TelemetryDto(UUID id, UUID machineId, Instant recordedAt, MachineStatus status, Double temperature, Long counter, Double speed, Double cycleTimeSeconds, Instant createdAt, Instant updatedAt) {
    public static TelemetryDto from(Telemetry e) { return new TelemetryDto(e.getId(), e.getMachineId(), e.getRecordedAt(), e.getStatus(), e.getTemperature(), e.getCounter(), e.getSpeed(), e.getCycleTimeSeconds(), e.getCreatedAt(), e.getUpdatedAt()); }
}
