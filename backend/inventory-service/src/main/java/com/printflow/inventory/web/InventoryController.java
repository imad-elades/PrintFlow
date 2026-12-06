package com.printflow.inventory.web;

import com.printflow.inventory.domain.MovementType;
import com.printflow.inventory.repository.StockMovementRepository;
import com.printflow.inventory.service.InventoryService;
import com.printflow.inventory.web.dto.*;
import com.printflow.inventory.web.dto.Requests.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class InventoryController {
    private static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_WAREHOUSE','ROLE_QUALITY','ROLE_SERVICE')";
    private static final String WH = "hasAnyAuthority('ROLE_ADMIN','ROLE_WAREHOUSE')";
    private static final String RESERVE = "hasAnyAuthority('ROLE_ADMIN','ROLE_WAREHOUSE','ROLE_PRODUCTION_MANAGER','ROLE_SERVICE')";
    private final InventoryService svc;
    private final StockMovementRepository movements;
    public InventoryController(InventoryService svc, StockMovementRepository movements) { this.svc = svc; this.movements = movements; }

    @PostMapping("/stock-movements") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WH)
    public StockMovementDto move(@Valid @RequestBody Movement m) { return svc.move(m); }

    @GetMapping("/stock-movements") @PreAuthorize(READ)
    public Page<StockMovementDto> movements(@RequestParam(required = false) UUID materialId, @RequestParam(required = false) MovementType type,
                                            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        Specification<com.printflow.inventory.domain.StockMovement> s = (r, q, cb) -> cb.conjunction();
        if (materialId != null) s = s.and((r, q, cb) -> cb.equal(r.get("materialId"), materialId));
        if (type != null) s = s.and((r, q, cb) -> cb.equal(r.get("type"), type));
        return movements.findAll(s, p).map(StockMovementDto::from);
    }

    @GetMapping("/stocks") @PreAuthorize(READ)
    public Page<StockView> stocks(@PageableDefault(size = 50, sort = "sku") Pageable p) { return svc.stocks(p); }

    @GetMapping("/stock-alerts") @PreAuthorize(READ)
    public List<StockView> alerts() { return svc.alerts(); }

    @PostMapping("/reservations") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(RESERVE)
    public StockReservationDto reserve(@Valid @RequestBody Reserve r) { return svc.reserve(r); }

    @GetMapping("/reservations") @PreAuthorize(READ)
    public List<StockReservationDto> reservations(@RequestParam UUID productionOrderId) { return svc.reservationsFor(productionOrderId); }

    @PostMapping("/reservations/{id}/release") @PreAuthorize(RESERVE)
    public StockReservationDto release(@PathVariable UUID id) { return svc.release(id); }

    @PostMapping("/reservations/{id}/consume") @PreAuthorize(RESERVE)
    public StockReservationDto consume(@PathVariable UUID id) { return svc.consume(id); }
}
