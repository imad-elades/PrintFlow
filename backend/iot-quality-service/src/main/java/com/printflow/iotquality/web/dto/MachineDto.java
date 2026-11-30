package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record MachineDto(UUID id, String code, String name, String type, MachineStatus status, Instant lastSeenAt, Instant createdAt, Instant updatedAt) {
    public static MachineDto from(Machine e) { return new MachineDto(e.getId(), e.getCode(), e.getName(), e.getType(), e.getStatus(), e.getLastSeenAt(), e.getCreatedAt(), e.getUpdatedAt()); }
}
