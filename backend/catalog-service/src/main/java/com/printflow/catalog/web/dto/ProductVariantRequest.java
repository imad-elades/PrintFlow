package com.printflow.catalog.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ProductVariantRequest(@NotNull UUID productId, @NotBlank @Size(max = 80) String sku, @NotBlank @Size(max = 20) String size, @NotBlank @Size(max = 40) String color, @PositiveOrZero BigDecimal extraPrice, Boolean active) {
    public void applyTo(ProductVariant e) {
        e.setProductId(productId);
        e.setSku(sku);
        e.setSize(size);
        e.setColor(color);
        if (extraPrice != null) e.setExtraPrice(extraPrice);
        if (active != null) e.setActive(active);
    }
}
