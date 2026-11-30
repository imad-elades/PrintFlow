package com.printflow.catalog.web;

import java.math.BigDecimal;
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
@RequestMapping("/api/product-variants")
public class ProductVariantController {

    private final ProductVariantRepository repo;
    public ProductVariantController(ProductVariantRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public Page<ProductVariantDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) UUID productId, @RequestParam(required = false) Boolean active, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<ProductVariant> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("sku")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("color")), "%" + search.toLowerCase() + "%")));
        if (productId != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("productId"), productId));
        if (active != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("active"), active));
        return repo.findAll(spec, pageable).map(ProductVariantDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public ProductVariantDto get(@PathVariable UUID id) {
        return repo.findById(id).map(ProductVariantDto::from).orElseThrow(() -> new NotFoundException("ProductVariant " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public ProductVariantDto create(@Valid @RequestBody ProductVariantRequest req) {
        ProductVariant e = new ProductVariant();
        req.applyTo(e);
        return ProductVariantDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public ProductVariantDto update(@PathVariable UUID id, @Valid @RequestBody ProductVariantRequest req) {
        ProductVariant e = repo.findById(id).orElseThrow(() -> new NotFoundException("ProductVariant " + id + " not found"));
        req.applyTo(e);
        return ProductVariantDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("ProductVariant " + id + " not found");
        repo.deleteById(id);
    }
}
