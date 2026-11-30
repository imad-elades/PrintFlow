package com.printflow.catalog.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ArtworkVersionDto(UUID id, UUID artworkId, Integer versionNumber, String fileUrl, ArtworkStatus status, String reviewComment, Instant createdAt, Instant updatedAt) {
    public static ArtworkVersionDto from(ArtworkVersion e) { return new ArtworkVersionDto(e.getId(), e.getArtworkId(), e.getVersionNumber(), e.getFileUrl(), e.getStatus(), e.getReviewComment(), e.getCreatedAt(), e.getUpdatedAt()); }
}
