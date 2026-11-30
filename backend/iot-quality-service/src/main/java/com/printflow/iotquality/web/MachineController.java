package com.printflow.iotquality.web;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import com.printflow.iotquality.repository.*;
import com.printflow.iotquality.web.dto.*;
import com.printflow.iotquality.web.error.NotFoundException;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/machines")
public class MachineController {

    private final MachineRepository repo;
    public MachineController(MachineRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_QUALITY', 'ROLE_MAINTENANCE')")
    public Page<MachineDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) MachineStatus status, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Machine> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("code")), "%" + search.toLowerCase() + "%"), cb.like(cb.lower(r.get("name")), "%" + search.toLowerCase() + "%")));
        if (status != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("status"), status));
        return repo.findAll(spec, pageable).map(MachineDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_QUALITY', 'ROLE_MAINTENANCE')")
    public MachineDto get(@PathVariable UUID id) {
        return repo.findById(id).map(MachineDto::from).orElseThrow(() -> new NotFoundException("Machine " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MAINTENANCE')")
    public MachineDto create(@Valid @RequestBody MachineRequest req) {
        Machine e = new Machine();
        req.applyTo(e);
        return MachineDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MAINTENANCE')")
    public MachineDto update(@PathVariable UUID id, @Valid @RequestBody MachineRequest req) {
        Machine e = repo.findById(id).orElseThrow(() -> new NotFoundException("Machine " + id + " not found"));
        req.applyTo(e);
        return MachineDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Machine " + id + " not found");
        repo.deleteById(id);
    }
}
