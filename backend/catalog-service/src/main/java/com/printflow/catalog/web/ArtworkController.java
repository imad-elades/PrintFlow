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
@RequestMapping("/api/artworks")
public class ArtworkController {

    private final ArtworkRepository repo;
    public ArtworkController(ArtworkRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public Page<ArtworkDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) UUID customerId, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Artwork> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("name")), "%" + search.toLowerCase() + "%")));
        if (customerId != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("customerId"), customerId));
        return repo.findAll(spec, pageable).map(ArtworkDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public ArtworkDto get(@PathVariable UUID id) {
        return repo.findById(id).map(ArtworkDto::from).orElseThrow(() -> new NotFoundException("Artwork " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES', 'ROLE_CUSTOMER')")
    public ArtworkDto create(@Valid @RequestBody ArtworkRequest req) {
        Artwork e = new Artwork();
        req.applyTo(e);
        return ArtworkDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES', 'ROLE_CUSTOMER')")
    public ArtworkDto update(@PathVariable UUID id, @Valid @RequestBody ArtworkRequest req) {
        Artwork e = repo.findById(id).orElseThrow(() -> new NotFoundException("Artwork " + id + " not found"));
        req.applyTo(e);
        return ArtworkDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Artwork " + id + " not found");
        repo.deleteById(id);
    }
}
