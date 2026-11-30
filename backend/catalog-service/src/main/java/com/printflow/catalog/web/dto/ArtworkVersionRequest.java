package com.printflow.catalog.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import jakarta.validation.constraints.*;

public record ArtworkVersionRequest(@NotNull UUID artworkId, @NotNull @Positive Integer versionNumber, @NotBlank @Size(max = 1000) String fileUrl) {
    public void applyTo(ArtworkVersion e) {
        e.setArtworkId(artworkId);
        e.setVersionNumber(versionNumber);
        e.setFileUrl(fileUrl);
    }
}
