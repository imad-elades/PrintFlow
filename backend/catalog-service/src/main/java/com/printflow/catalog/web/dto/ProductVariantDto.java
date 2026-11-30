package com.printflow.catalog.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ProductVariantDto(UUID id, UUID productId, String sku, String size, String color, BigDecimal extraPrice, Boolean active, Instant createdAt, Instant updatedAt) {
    public static ProductVariantDto from(ProductVariant e) { return new ProductVariantDto(e.getId(), e.getProductId(), e.getSku(), e.getSize(), e.getColor(), e.getExtraPrice(), e.getActive(), e.getCreatedAt(), e.getUpdatedAt()); }
}
