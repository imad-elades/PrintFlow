package com.printflow.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.inventory.domain.*;
import jakarta.validation.constraints.*;

public record MaterialDto(UUID id, String sku, String barcode, String name, MaterialCategory category, String unit, BigDecimal minThreshold, BigDecimal onHand, BigDecimal reserved, Boolean active, Instant createdAt, Instant updatedAt) {
    public static MaterialDto from(Material e) { return new MaterialDto(e.getId(), e.getSku(), e.getBarcode(), e.getName(), e.getCategory(), e.getUnit(), e.getMinThreshold(), e.getOnHand(), e.getReserved(), e.getActive(), e.getCreatedAt(), e.getUpdatedAt()); }
}
