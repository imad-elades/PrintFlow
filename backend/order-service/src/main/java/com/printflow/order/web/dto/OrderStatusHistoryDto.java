package com.printflow.order.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.order.domain.*;
import jakarta.validation.constraints.*;

public record OrderStatusHistoryDto(UUID id, UUID orderId, String fromStatus, String toStatus, String changedBy, Instant changedAt, String comment, Instant createdAt, Instant updatedAt) {
    public static OrderStatusHistoryDto from(OrderStatusHistory e) { return new OrderStatusHistoryDto(e.getId(), e.getOrderId(), e.getFromStatus(), e.getToStatus(), e.getChangedBy(), e.getChangedAt(), e.getComment(), e.getCreatedAt(), e.getUpdatedAt()); }
}
