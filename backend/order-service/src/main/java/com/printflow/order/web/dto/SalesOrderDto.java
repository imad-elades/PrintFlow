package com.printflow.order.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.printflow.order.domain.*;
import jakarta.validation.constraints.*;

public record SalesOrderDto(UUID id, String orderNumber, UUID customerId, UUID quoteId, OrderStatus status, BigDecimal totalAmount, LocalDate requiredDate, UUID productionOrderId, String notes, Instant createdAt, Instant updatedAt) {
    public static SalesOrderDto from(SalesOrder e) { return new SalesOrderDto(e.getId(), e.getOrderNumber(), e.getCustomerId(), e.getQuoteId(), e.getStatus(), e.getTotalAmount(), e.getRequiredDate(), e.getProductionOrderId(), e.getNotes(), e.getCreatedAt(), e.getUpdatedAt()); }
}
