package com.printflow.order.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import com.printflow.order.domain.*;
import jakarta.validation.constraints.*;

public record QuoteDto(UUID id, UUID customerId, QuoteStatus status, LocalDate validUntil, BigDecimal totalAmount, String currency, String notes, Instant createdAt, Instant updatedAt) {
    public static QuoteDto from(Quote e) { return new QuoteDto(e.getId(), e.getCustomerId(), e.getStatus(), e.getValidUntil(), e.getTotalAmount(), e.getCurrency(), e.getNotes(), e.getCreatedAt(), e.getUpdatedAt()); }
}
