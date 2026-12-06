package com.printflow.order.web;

import com.printflow.order.domain.OrderStatus;
import com.printflow.order.service.OrderService;
import com.printflow.order.web.dto.*;
import com.printflow.order.web.dto.Details.OrderDetail;
import com.printflow.order.web.dto.Requests.*;
import com.printflow.order.web.error.BadRequestException;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY','ROLE_SERVICE')";
    private static final String SALES = "hasAnyAuthority('ROLE_ADMIN','ROLE_SALES')";
    private final OrderService svc;
    public OrderController(OrderService svc) { this.svc = svc; }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(SALES)
    public OrderDetail create(@Valid @RequestBody CreateOrder req) { return svc.create(req); }

    @GetMapping @PreAuthorize(READ)
    public Page<SalesOrderDto> list(@RequestParam(required = false) OrderStatus status, @RequestParam(required = false) UUID customerId,
                                    @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        return svc.list(status, customerId, p);
    }

    @GetMapping("/stats") @PreAuthorize(READ)
    public Map<String, Long> stats() { return svc.stats(); }

    /** Customer portal / mobile client: the caller's own orders. */
    @PostMapping("/mine") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAnyAuthority('ROLE_CUSTOMER')")
    public OrderDetail createMine(@Valid @RequestBody CreateMyOrder req) { return svc.createForMe(req); }

    @GetMapping("/mine") @PreAuthorize("hasAnyAuthority('ROLE_CUSTOMER','ROLE_ADMIN')")
    public Page<SalesOrderDto> mine(@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) { return svc.mine(p); }

    @GetMapping("/{id}") @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY','ROLE_CUSTOMER')")
    public OrderDetail get(@PathVariable UUID id) {
        OrderDetail d = svc.get(id);
        svc.assertCanView(d);
        return d;
    }

    @PostMapping("/{id}/confirm") @PreAuthorize(SALES)
    public OrderDetail confirm(@PathVariable UUID id) { return svc.confirm(id); }

    @PostMapping("/{id}/retry-production") @PreAuthorize(SALES)
    public OrderDetail retry(@PathVariable UUID id) { return svc.retryProduction(id); }

    /** Generic lifecycle transition; the allowed roles depend on the target status (checked in the service). */
    @PostMapping("/{id}/transition") @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY','ROLE_SERVICE')")
    public OrderDetail transition(@PathVariable UUID id, @Valid @RequestBody Transition t) {
        OrderStatus to;
        try { to = OrderStatus.valueOf(t.toStatus()); } catch (IllegalArgumentException e) { throw new BadRequestException("Unknown status " + t.toStatus()); }
        return svc.transition(id, to, t.comment());
    }
}
