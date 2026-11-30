package com.printflow.production.web;

import java.util.UUID;
import com.printflow.production.domain.*;
import com.printflow.production.repository.*;
import com.printflow.production.web.dto.*;
import com.printflow.production.web.error.NotFoundException;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/workstations")
public class WorkstationController {

    private final WorkstationRepository repo;
    public WorkstationController(WorkstationRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_SALES', 'ROLE_MAINTENANCE')")
    public Page<WorkstationDto> list(@RequestParam(required = false) String search, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Workstation> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("code")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("name")), "%" + search.toLowerCase() + "%")));
        return repo.findAll(spec, pageable).map(WorkstationDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_WAREHOUSE', 'ROLE_QUALITY', 'ROLE_SALES', 'ROLE_MAINTENANCE')")
    public WorkstationDto get(@PathVariable UUID id) {
        return repo.findById(id).map(WorkstationDto::from).orElseThrow(() -> new NotFoundException("Workstation " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_PRODUCTION_MANAGER')")
    public WorkstationDto create(@Valid @RequestBody WorkstationRequest req) {
        Workstation e = new Workstation();
        req.applyTo(e);
        return WorkstationDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_PRODUCTION_MANAGER')")
    public WorkstationDto update(@PathVariable UUID id, @Valid @RequestBody WorkstationRequest req) {
        Workstation e = repo.findById(id).orElseThrow(() -> new NotFoundException("Workstation " + id + " not found"));
        req.applyTo(e);
        return WorkstationDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Workstation " + id + " not found");
        repo.deleteById(id);
    }
}
