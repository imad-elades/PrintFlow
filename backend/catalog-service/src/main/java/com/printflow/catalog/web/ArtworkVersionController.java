package com.printflow.catalog.web;

import java.util.UUID;
import java.util.UUID;
import com.printflow.catalog.domain.*;
import com.printflow.catalog.repository.*;
import com.printflow.catalog.web.dto.*;
import com.printflow.catalog.web.error.NotFoundException;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/artwork-versions")
public class ArtworkVersionController {

    private final ArtworkVersionRepository repo;
    public ArtworkVersionController(ArtworkVersionRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public Page<ArtworkVersionDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) UUID artworkId, @RequestParam(required = false) ArtworkStatus status, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<ArtworkVersion> spec = (r, q, cb) -> cb.conjunction();
        if (artworkId != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("artworkId"), artworkId));
        if (status != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("status"), status));
        return repo.findAll(spec, pageable).map(ArtworkVersionDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public ArtworkVersionDto get(@PathVariable UUID id) {
        return repo.findById(id).map(ArtworkVersionDto::from).orElseThrow(() -> new NotFoundException("ArtworkVersion " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES', 'ROLE_CUSTOMER')")
    public ArtworkVersionDto create(@Valid @RequestBody ArtworkVersionRequest req) {
        ArtworkVersion e = new ArtworkVersion();
        req.applyTo(e);
        return ArtworkVersionDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES', 'ROLE_CUSTOMER')")
    public ArtworkVersionDto update(@PathVariable UUID id, @Valid @RequestBody ArtworkVersionRequest req) {
        ArtworkVersion e = repo.findById(id).orElseThrow(() -> new NotFoundException("ArtworkVersion " + id + " not found"));
        req.applyTo(e);
        return ArtworkVersionDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("ArtworkVersion " + id + " not found");
        repo.deleteById(id);
    }
}
