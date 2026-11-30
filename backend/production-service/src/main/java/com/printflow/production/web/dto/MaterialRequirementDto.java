package com.printflow.production.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.production.domain.*;
import jakarta.validation.constraints.*;

public record MaterialRequirementDto(UUID id, UUID productionOrderId, UUID materialId, BigDecimal quantity, UUID reservationId, Instant createdAt, Instant updatedAt) {
    public static MaterialRequirementDto from(MaterialRequirement e) { return new MaterialRequirementDto(e.getId(), e.getProductionOrderId(), e.getMaterialId(), e.getQuantity(), e.getReservationId(), e.getCreatedAt(), e.getUpdatedAt()); }
}
