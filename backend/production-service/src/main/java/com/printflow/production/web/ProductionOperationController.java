package com.printflow.production.web;

import com.printflow.production.service.ProductionService;
import com.printflow.production.web.dto.*;
import com.printflow.production.web.dto.Requests.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/production-operations")
public class ProductionOperationController {
    private static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_WAREHOUSE','ROLE_QUALITY','ROLE_SALES')";
    private static final String EXEC = "hasAnyAuthority('ROLE_ADMIN','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR')";
    private final ProductionService svc;
    public ProductionOperationController(ProductionService svc) { this.svc = svc; }

    @GetMapping @PreAuthorize(READ)
    public List<ProductionOperationDto> list(@RequestParam(required = false) UUID productionOrderId, @RequestParam(required = false) String assignedTo) {
        return svc.operations(productionOrderId, assignedTo);
    }

    /** Mobile operator space: my READY / RUNNING operations. */
    @GetMapping("/mine") @PreAuthorize(EXEC)
    public List<ProductionOperationDto> mine() { return svc.myTasks(); }

    @GetMapping("/{id}") @PreAuthorize(READ)
    public ProductionOperationDto get(@PathVariable UUID id) { return svc.operation(id); }

    @PutMapping("/{id}/assignment") @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_PRODUCTION_MANAGER')")
    public ProductionOperationDto assign(@PathVariable UUID id, @RequestBody Assign a) { return svc.assign(id, a); }

    @PostMapping("/{id}/start") @PreAuthorize(EXEC)
    public ProductionOperationDto start(@PathVariable UUID id) { return svc.startOperation(id); }

    @PostMapping("/{id}/complete") @PreAuthorize(EXEC)
    public ProductionOperationDto complete(@PathVariable UUID id, @Valid @RequestBody Complete c) { return svc.completeOperation(id, c); }
}
