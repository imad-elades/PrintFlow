package com.printflow.catalog.web;

import java.math.BigDecimal;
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
@RequestMapping("/api/products")
public class ProductController {

    private final ProductRepository repo; private final ProductVariantRepository variants;
    public ProductController(ProductRepository repo, ProductVariantRepository variants) { this.repo = repo; this.variants = variants; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public Page<ProductDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) GarmentCategory category, @RequestParam(required = false) Boolean active, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Product> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("name")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("reference")), "%" + search.toLowerCase() + "%")));
        if (category != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("category"), category));
        if (active != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("active"), active));
        return repo.findAll(spec, pageable).map(ProductDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_MAINTENANCE', 'ROLE_CUSTOMER')")
    public ProductDto get(@PathVariable UUID id) {
        return repo.findById(id).map(ProductDto::from).orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public ProductDto create(@Valid @RequestBody ProductRequest req) {
        Product e = new Product();
        req.applyTo(e);
        return ProductDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public ProductDto update(@PathVariable UUID id, @Valid @RequestBody ProductRequest req) {
        Product e = repo.findById(id).orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
        req.applyTo(e);
        return ProductDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    @org.springframework.transaction.annotation.Transactional
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Product " + id + " not found");
        variants.deleteAll(variants.findByProductId(id));   // no FK between the tables: never leave orphan variants
        repo.deleteById(id);
    }
}
