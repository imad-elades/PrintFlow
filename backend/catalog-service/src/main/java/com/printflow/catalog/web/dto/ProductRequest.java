package com.printflow.catalog.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ProductRequest(@NotBlank @Size(max = 60) String reference, @NotBlank @Size(max = 255) String name, @NotNull GarmentCategory category, @Size(max = 4000) String description, @NotNull @PositiveOrZero BigDecimal basePrice, Boolean active) {
    public void applyTo(Product e) {
        e.setReference(reference);
        e.setName(name);
        e.setCategory(category);
        e.setDescription(description);
        e.setBasePrice(basePrice);
        if (active != null) e.setActive(active);
    }
}
