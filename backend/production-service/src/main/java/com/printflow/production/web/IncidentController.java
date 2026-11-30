package com.printflow.production.web;

import com.printflow.production.domain.*;
import com.printflow.production.repository.*;
import com.printflow.production.security.CurrentUser;
import com.printflow.production.web.dto.*;
import com.printflow.production.web.dto.Requests.ReportIncident;
import com.printflow.production.web.error.NotFoundException;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {
    private final IncidentRepository repo;
    private final ProductionOrderRepository orders;
    public IncidentController(IncidentRepository repo, ProductionOrderRepository orders) { this.repo = repo; this.orders = orders; }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR')")
    public IncidentDto report(@RequestParam UUID productionOrderId, @Valid @RequestBody ReportIncident r) {
        if (!orders.existsById(productionOrderId)) throw new NotFoundException("ProductionOrder " + productionOrderId + " not found");
        Incident i = new Incident();
        i.setProductionOrderId(productionOrderId); i.setOperationId(r.operationId()); i.setSeverity(r.severity());
        i.setDescription(r.description()); i.setReportedBy(CurrentUser.username());
        return IncidentDto.from(repo.save(i));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY')")
    public Page<IncidentDto> list(@RequestParam(required = false) UUID productionOrderId, @RequestParam(required = false) IncidentSeverity severity,
                                  @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        Specification<Incident> s = (r, q, cb) -> cb.conjunction();
        if (productionOrderId != null) s = s.and((r, q, cb) -> cb.equal(r.get("productionOrderId"), productionOrderId));
        if (severity != null) s = s.and((r, q, cb) -> cb.equal(r.get("severity"), severity));
        return repo.findAll(s, p).map(IncidentDto::from);
    }
}
