package com.printflow.catalog.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ArtworkDto(UUID id, UUID customerId, String name, String notes, Instant createdAt, Instant updatedAt) {
    public static ArtworkDto from(Artwork e) { return new ArtworkDto(e.getId(), e.getCustomerId(), e.getName(), e.getNotes(), e.getCreatedAt(), e.getUpdatedAt()); }
}
