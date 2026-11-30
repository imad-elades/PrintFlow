package com.printflow.customer.web;

import java.util.UUID;
import java.util.UUID;
import com.printflow.customer.domain.*;
import com.printflow.customer.repository.*;
import com.printflow.customer.web.dto.*;
import com.printflow.customer.web.error.NotFoundException;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/addresses")
public class AddressController {

    private final AddressRepository repo;
    public AddressController(AddressRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER')")
    public Page<AddressDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) UUID customerId, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Address> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("street")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("city")), "%" + search.toLowerCase() + "%")));
        if (customerId != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("customerId"), customerId));
        return repo.findAll(spec, pageable).map(AddressDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER')")
    public AddressDto get(@PathVariable UUID id) {
        return repo.findById(id).map(AddressDto::from).orElseThrow(() -> new NotFoundException("Address " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public AddressDto create(@Valid @RequestBody AddressRequest req) {
        Address e = new Address();
        req.applyTo(e);
        return AddressDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public AddressDto update(@PathVariable UUID id, @Valid @RequestBody AddressRequest req) {
        Address e = repo.findById(id).orElseThrow(() -> new NotFoundException("Address " + id + " not found"));
        req.applyTo(e);
        return AddressDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Address " + id + " not found");
        repo.deleteById(id);
    }
}
