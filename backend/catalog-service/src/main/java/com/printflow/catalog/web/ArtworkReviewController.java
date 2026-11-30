package com.printflow.catalog.web;

import com.printflow.catalog.domain.ArtworkStatus;
import com.printflow.catalog.domain.ArtworkVersion;
import com.printflow.catalog.repository.ArtworkVersionRepository;
import com.printflow.catalog.web.dto.ArtworkVersionDto;
import com.printflow.catalog.web.error.ConflictException;
import com.printflow.catalog.web.error.NotFoundException;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Validation workflow of artwork files (RG02: production cannot start without an APPROVED artwork). */
@RestController
@RequestMapping("/api/artwork-versions/{id}")
public class ArtworkReviewController {
    public record Review(String comment) {}

    private final ArtworkVersionRepository repo;
    public ArtworkReviewController(ArtworkVersionRepository repo) { this.repo = repo; }

    @PostMapping("/approve")
    @Transactional
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_SALES')")
    public ArtworkVersionDto approve(@PathVariable UUID id, @RequestBody(required = false) Review r) { return decide(id, ArtworkStatus.APPROVED, r); }

    @PostMapping("/reject")
    @Transactional
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_SALES')")
    public ArtworkVersionDto reject(@PathVariable UUID id, @RequestBody(required = false) Review r) { return decide(id, ArtworkStatus.REJECTED, r); }

    private ArtworkVersionDto decide(UUID id, ArtworkStatus status, Review r) {
        ArtworkVersion v = repo.findById(id).orElseThrow(() -> new NotFoundException("ArtworkVersion " + id + " not found"));
        if (v.getStatus() != ArtworkStatus.PENDING) throw new ConflictException("Artwork version already " + v.getStatus());
        v.setStatus(status);
        v.setReviewComment(r == null ? null : r.comment());
        return ArtworkVersionDto.from(repo.save(v));
    }
}
