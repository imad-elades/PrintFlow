package com.printflow.customer.web;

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
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerRepository repo;
    public CustomerController(CustomerRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER')")
    public Page<CustomerDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) Boolean active, @RequestParam(required = false) CustomerType type, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Customer> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("displayName")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("customerCode")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("email")), "%" + search.toLowerCase() + "%")));
        if (active != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("active"), active));
        if (type != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("type"), type));
        return repo.findAll(spec, pageable).map(CustomerDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SALES', 'ROLE_PRODUCTION_MANAGER')")
    public CustomerDto get(@PathVariable UUID id) {
        return repo.findById(id).map(CustomerDto::from).orElseThrow(() -> new NotFoundException("Customer " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public CustomerDto create(@Valid @RequestBody CustomerRequest req) {
        Customer e = new Customer();
        req.applyTo(e);
        return CustomerDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_SALES')")
    public CustomerDto update(@PathVariable UUID id, @Valid @RequestBody CustomerRequest req) {
        Customer e = repo.findById(id).orElseThrow(() -> new NotFoundException("Customer " + id + " not found"));
        req.applyTo(e);
        return CustomerDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Customer " + id + " not found");
        repo.deleteById(id);
    }
}
