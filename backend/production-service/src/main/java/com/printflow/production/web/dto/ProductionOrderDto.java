package com.printflow.production.web.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.printflow.production.domain.*;
import jakarta.validation.constraints.*;

public record ProductionOrderDto(UUID id, String reference, UUID orderId, String orderNumber, ProductionStatus status, Integer plannedQuantity, Integer producedQuantity, Integer goodQuantity, Integer rejectedQuantity, LocalDate dueDate, Instant startedAt, Instant completedAt, String notes, Instant createdAt, Instant updatedAt) {
    public static ProductionOrderDto from(ProductionOrder e) { return new ProductionOrderDto(e.getId(), e.getReference(), e.getOrderId(), e.getOrderNumber(), e.getStatus(), e.getPlannedQuantity(), e.getProducedQuantity(), e.getGoodQuantity(), e.getRejectedQuantity(), e.getDueDate(), e.getStartedAt(), e.getCompletedAt(), e.getNotes(), e.getCreatedAt(), e.getUpdatedAt()); }
}
