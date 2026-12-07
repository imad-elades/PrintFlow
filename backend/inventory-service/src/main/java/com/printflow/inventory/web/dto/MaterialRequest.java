package com.printflow.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.inventory.domain.*;
import jakarta.validation.constraints.*;

public record MaterialRequest(@NotBlank @Size(max = 60) String sku, @Size(max = 128) String barcode, @NotBlank @Size(max = 255) String name, @NotNull MaterialCategory category, @NotBlank @Size(max = 20) String unit, @PositiveOrZero BigDecimal minThreshold, Boolean active) {
    public void applyTo(Material e) {
        e.setSku(sku);
        e.setBarcode(barcode == null || barcode.isBlank() ? null : barcode.trim());
        e.setName(name);
        e.setCategory(category);
        e.setUnit(unit);
        if (minThreshold != null) e.setMinThreshold(minThreshold);
        if (active != null) e.setActive(active);
    }
}
