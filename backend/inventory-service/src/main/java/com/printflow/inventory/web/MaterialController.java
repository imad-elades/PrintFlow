package com.printflow.inventory.web;

import java.math.BigDecimal;
import java.util.UUID;
import com.printflow.inventory.domain.*;
import com.printflow.inventory.repository.*;
import com.printflow.inventory.web.dto.*;
import com.printflow.inventory.web.error.NotFoundException;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/materials")
public class MaterialController {

    private static final String READ = "hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_WAREHOUSE', 'ROLE_QUALITY')";

    private final MaterialRepository repo;
    public MaterialController(MaterialRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize(READ)
    public Page<MaterialDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) MaterialCategory category, @RequestParam(required = false) Boolean active, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Material> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) {
            String pat = "%" + search.toLowerCase() + "%";
            spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("sku")), pat), cb.like(cb.lower(cb.coalesce(r.get("barcode"), "")), pat), cb.like(cb.lower(r.get("name")), pat)));
        }
        if (category != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("category"), category));
        if (active != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("active"), active));
        return repo.findAll(spec, pageable).map(MaterialDto::from);
    }

    @GetMapping("/by-code/{code}")
    @PreAuthorize(READ)
    public MaterialDto byCode(@PathVariable String code) {
        String c = code == null ? "" : code.trim();
        if (c.isEmpty()) throw new NotFoundException("Material code empty");
        return repo.findByBarcode(c)
            .or(() -> repo.findBySku(c))
            .or(() -> repo.findByBarcodeIgnoreCase(c))
            .or(() -> repo.findBySkuIgnoreCase(c))
            .map(MaterialDto::from)
            .orElseThrow(() -> new NotFoundException("Material code " + c + " not found"));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public MaterialDto get(@PathVariable UUID id) {
        return repo.findById(id).map(MaterialDto::from).orElseThrow(() -> new NotFoundException("Material " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_WAREHOUSE')")
    public MaterialDto create(@Valid @RequestBody MaterialRequest req) {
        Material e = new Material();
        req.applyTo(e);
        return MaterialDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_WAREHOUSE')")
    public MaterialDto update(@PathVariable UUID id, @Valid @RequestBody MaterialRequest req) {
        Material e = repo.findById(id).orElseThrow(() -> new NotFoundException("Material " + id + " not found"));
        req.applyTo(e);
        return MaterialDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Material " + id + " not found");
        repo.deleteById(id);
    }
}
