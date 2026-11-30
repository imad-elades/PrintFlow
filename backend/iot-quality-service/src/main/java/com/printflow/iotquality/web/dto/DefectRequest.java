package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record DefectRequest(@NotNull UUID inspectionId, @NotBlank @Size(max = 255) String defectType, @NotNull @Positive Integer quantity, @Size(max = 4000) String description) {
    public void applyTo(Defect e) {
        e.setInspectionId(inspectionId);
        e.setDefectType(defectType);
        e.setQuantity(quantity);
        e.setDescription(description);
    }
}
