package com.printflow.production.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.production.domain.*;
import jakarta.validation.constraints.*;

public record WorkstationRequest(@NotBlank @Size(max = 40) String code, @NotBlank @Size(max = 255) String name, @Size(max = 40) String machineCode, Boolean active) {
    public void applyTo(Workstation e) {
        e.setCode(code);
        e.setName(name);
        e.setMachineCode(machineCode);
        if (active != null) e.setActive(active);
    }
}
