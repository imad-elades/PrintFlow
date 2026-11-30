package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record DefectDto(UUID id, UUID inspectionId, String defectType, Integer quantity, String description, Instant createdAt, Instant updatedAt) {
    public static DefectDto from(Defect e) { return new DefectDto(e.getId(), e.getInspectionId(), e.getDefectType(), e.getQuantity(), e.getDescription(), e.getCreatedAt(), e.getUpdatedAt()); }
}
