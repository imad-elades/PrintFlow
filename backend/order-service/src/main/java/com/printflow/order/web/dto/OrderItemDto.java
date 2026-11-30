package com.printflow.order.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.order.domain.*;
import jakarta.validation.constraints.*;

public record OrderItemDto(UUID id, UUID orderId, UUID productId, UUID productVariantId, String description, Integer quantity, BigDecimal unitPrice, UUID artworkVersionId, String customizationNotes, Instant createdAt, Instant updatedAt) {
    public static OrderItemDto from(OrderItem e) { return new OrderItemDto(e.getId(), e.getOrderId(), e.getProductId(), e.getProductVariantId(), e.getDescription(), e.getQuantity(), e.getUnitPrice(), e.getArtworkVersionId(), e.getCustomizationNotes(), e.getCreatedAt(), e.getUpdatedAt()); }
}
