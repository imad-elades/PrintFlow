package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record MachineRequest(@NotBlank @Size(max = 40) String code, @NotBlank @Size(max = 255) String name, @Size(max = 255) String type, MachineStatus status) {
    public void applyTo(Machine e) {
        e.setCode(code);
        e.setName(name);
        e.setType(type);
        if (status != null) e.setStatus(status);
    }
}
