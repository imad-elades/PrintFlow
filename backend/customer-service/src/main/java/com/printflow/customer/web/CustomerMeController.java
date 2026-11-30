package com.printflow.customer.web;

import com.printflow.customer.repository.CustomerRepository;
import com.printflow.customer.security.CurrentUser;
import com.printflow.customer.web.dto.CustomerDto;
import com.printflow.customer.web.error.NotFoundException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer portal (mobile client space): the authenticated user's own customer record, matched on the token email. */
@RestController
@RequestMapping("/api/customers/me")
public class CustomerMeController {
    private final CustomerRepository repo;
    public CustomerMeController(CustomerRepository repo) { this.repo = repo; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_CUSTOMER','ROLE_ADMIN')")
    public CustomerDto me() {
        String email = CurrentUser.email();
        if (email == null) throw new NotFoundException("No email claim in token");
        return repo.findFirstByEmailIgnoreCase(email).map(CustomerDto::from)
            .orElseThrow(() -> new NotFoundException("No customer record linked to " + email));
    }
}
