package com.printflow.order.web;

import com.printflow.order.domain.QuoteStatus;
import com.printflow.order.service.QuoteService;
import com.printflow.order.web.dto.*;
import com.printflow.order.web.dto.Details.*;
import com.printflow.order.web.dto.Requests.CreateQuote;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/quotes")
public class QuoteController {
    private static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_SALES','ROLE_PRODUCTION_MANAGER','ROLE_SERVICE')";
    private static final String WRITE = "hasAnyAuthority('ROLE_ADMIN','ROLE_SALES')";
    private final QuoteService svc;
    public QuoteController(QuoteService svc) { this.svc = svc; }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    public QuoteDetail create(@Valid @RequestBody CreateQuote req) { return svc.create(req); }

    @GetMapping @PreAuthorize(READ)
    public Page<QuoteDto> list(@RequestParam(required = false) UUID customerId, @RequestParam(required = false) QuoteStatus status,
                               @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        return svc.list(customerId, status, p);
    }

    @GetMapping("/{id}") @PreAuthorize(READ)
    public QuoteDetail get(@PathVariable UUID id) { return svc.get(id); }

    @PostMapping("/{id}/send") @PreAuthorize(WRITE)
    public QuoteDetail send(@PathVariable UUID id) { return svc.send(id); }

    @PostMapping("/{id}/accept") @PreAuthorize(WRITE)
    public OrderDetail accept(@PathVariable UUID id) { return svc.accept(id); }

    @PostMapping("/{id}/reject") @PreAuthorize(WRITE)
    public QuoteDetail reject(@PathVariable UUID id) { return svc.reject(id); }
}
