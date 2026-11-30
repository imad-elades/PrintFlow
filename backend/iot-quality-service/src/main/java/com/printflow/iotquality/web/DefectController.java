package com.printflow.iotquality.web;

import java.util.UUID;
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
@RequestMapping("/api/defects")
public class DefectController {

    private final DefectRepository repo;
    public DefectController(DefectRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_QUALITY', 'ROLE_MAINTENANCE')")
    public Page<DefectDto> list(@RequestParam(required = false) String search, @RequestParam(required = false) UUID inspectionId, @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Defect> spec = (r, q, cb) -> cb.conjunction();
        if (search != null && !search.isBlank()) spec = spec.and((r, q, cb) -> cb.or(cb.like(cb.lower(r.get("defectType")), "%" + search.toLowerCase() + "%")));
        if (inspectionId != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("inspectionId"), inspectionId));
        return repo.findAll(spec, pageable).map(DefectDto::from);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_PRODUCTION_MANAGER', 'ROLE_OPERATOR', 'ROLE_QUALITY', 'ROLE_MAINTENANCE')")
    public DefectDto get(@PathVariable UUID id) {
        return repo.findById(id).map(DefectDto::from).orElseThrow(() -> new NotFoundException("Defect " + id + " not found"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_QUALITY')")
    public DefectDto create(@Valid @RequestBody DefectRequest req) {
        Defect e = new Defect();
        req.applyTo(e);
        return DefectDto.from(repo.save(e));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_QUALITY')")
    public DefectDto update(@PathVariable UUID id, @Valid @RequestBody DefectRequest req) {
        Defect e = repo.findById(id).orElseThrow(() -> new NotFoundException("Defect " + id + " not found"));
        req.applyTo(e);
        return DefectDto.from(repo.save(e));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_QUALITY')")
    public void delete(@PathVariable UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Defect " + id + " not found");
        repo.deleteById(id);
    }
}
