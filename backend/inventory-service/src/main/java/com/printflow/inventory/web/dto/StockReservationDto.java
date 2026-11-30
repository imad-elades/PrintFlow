package com.printflow.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.inventory.domain.*;
import jakarta.validation.constraints.*;

public record StockReservationDto(UUID id, UUID materialId, UUID productionOrderId, BigDecimal requestedQuantity, BigDecimal reservedQuantity, ReservationStatus status, Instant createdAt, Instant updatedAt) {
    public static StockReservationDto from(StockReservation e) { return new StockReservationDto(e.getId(), e.getMaterialId(), e.getProductionOrderId(), e.getRequestedQuantity(), e.getReservedQuantity(), e.getStatus(), e.getCreatedAt(), e.getUpdatedAt()); }
}
