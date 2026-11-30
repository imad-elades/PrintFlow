package com.printflow.catalog.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ArtworkRequest(@NotNull UUID customerId, @NotBlank @Size(max = 255) String name, @Size(max = 4000) String notes) {
    public void applyTo(Artwork e) {
        e.setCustomerId(customerId);
        e.setName(name);
        e.setNotes(notes);
    }
}
