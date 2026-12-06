package com.printflow.production.web;

import com.printflow.production.domain.ProductionStatus;
import com.printflow.production.service.ProductionService;
import com.printflow.production.web.dto.*;
import com.printflow.production.web.dto.Details.*;
import com.printflow.production.web.dto.Requests.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/production-orders")
public class ProductionOrderController {
    private static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_WAREHOUSE','ROLE_QUALITY','ROLE_SALES','ROLE_SERVICE')";
    private static final String PM = "hasAnyAuthority('ROLE_ADMIN','ROLE_PRODUCTION_MANAGER')";
    private final ProductionService svc;
    public ProductionOrderController(ProductionService svc) { this.svc = svc; }

    /** Called by order-service when an order is confirmed. Idempotent on orderId: 201 when created, 200 when it already existed. */
    @PostMapping @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_PRODUCTION_MANAGER','ROLE_SALES','ROLE_SERVICE')")
    public ResponseEntity<ProductionOrderDto> create(@Valid @RequestBody CreateProductionOrder req) {
        ProductionService.Created c = svc.create(req);
        return ResponseEntity.status(c.created() ? HttpStatus.CREATED : HttpStatus.OK).body(c.detail().order());
    }

    @GetMapping @PreAuthorize(READ)
    public Page<ProductionOrderDto> list(@RequestParam(required = false) ProductionStatus status,
                                         @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) { return svc.list(status, p); }

    @GetMapping("/late") @PreAuthorize(READ)
    public List<ProductionOrderDto> late() { return svc.late(); }

    @GetMapping("/stats") @PreAuthorize(READ)
    public Stats stats() { return svc.stats(); }

    @GetMapping("/{id}") @PreAuthorize(READ)
    public ProductionOrderDetail get(@PathVariable UUID id) { return svc.get(id); }

    @PutMapping("/{id}/requirements") @PreAuthorize(PM)
    public ProductionOrderDetail requirements(@PathVariable UUID id, @Valid @RequestBody Requirements r) { return svc.setRequirements(id, r); }

    @PostMapping("/{id}/release") @PreAuthorize(PM)
    public ProductionOrderDetail release(@PathVariable UUID id) { return svc.release(id); }

    @PostMapping("/{id}/start") @PreAuthorize(PM)
    public ProductionOrderDetail start(@PathVariable UUID id) { return svc.start(id); }

    @PostMapping("/{id}/pause") @PreAuthorize(PM)
    public ProductionOrderDetail pause(@PathVariable UUID id) { return svc.pause(id); }

    @PostMapping("/{id}/resume") @PreAuthorize(PM)
    public ProductionOrderDetail resume(@PathVariable UUID id) { return svc.resume(id); }

    @PostMapping("/{id}/cancel") @PreAuthorize(PM)
    public ProductionOrderDetail cancel(@PathVariable UUID id) { return svc.cancel(id); }
}
