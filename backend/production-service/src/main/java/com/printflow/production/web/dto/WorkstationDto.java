package com.printflow.production.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.production.domain.*;
import jakarta.validation.constraints.*;

public record WorkstationDto(UUID id, String code, String name, String machineCode, Boolean active, Instant createdAt, Instant updatedAt) {
    public static WorkstationDto from(Workstation e) { return new WorkstationDto(e.getId(), e.getCode(), e.getName(), e.getMachineCode(), e.getActive(), e.getCreatedAt(), e.getUpdatedAt()); }
}
