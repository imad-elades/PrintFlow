package com.printflow.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.inventory.domain.*;
import jakarta.validation.constraints.*;

public record StockMovementDto(UUID id, UUID materialId, MovementType type, BigDecimal quantity, String reason, String reference, String createdBy, Instant createdAt, Instant updatedAt) {
    public static StockMovementDto from(StockMovement e) { return new StockMovementDto(e.getId(), e.getMaterialId(), e.getType(), e.getQuantity(), e.getReason(), e.getReference(), e.getCreatedBy(), e.getCreatedAt(), e.getUpdatedAt()); }
}
