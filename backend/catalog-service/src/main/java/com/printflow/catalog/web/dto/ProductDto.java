package com.printflow.catalog.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ProductDto(UUID id, String reference, String name, GarmentCategory category, String description, BigDecimal basePrice, Boolean active, Instant createdAt, Instant updatedAt) {
    public static ProductDto from(Product e) { return new ProductDto(e.getId(), e.getReference(), e.getName(), e.getCategory(), e.getDescription(), e.getBasePrice(), e.getActive(), e.getCreatedAt(), e.getUpdatedAt()); }
}
