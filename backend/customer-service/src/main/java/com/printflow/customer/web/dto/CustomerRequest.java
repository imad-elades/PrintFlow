package com.printflow.customer.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.customer.domain.*;
import jakarta.validation.constraints.*;

public record CustomerRequest(@NotBlank @Size(max = 40) String customerCode, @NotNull CustomerType type, @NotBlank @Size(max = 255) String displayName, @Size(max = 255) String email, @Size(max = 40) String phone, @Size(max = 40) String ice, Boolean active) {
    public void applyTo(Customer e) {
        e.setCustomerCode(customerCode);
        e.setType(type);
        e.setDisplayName(displayName);
        e.setEmail(email);
        e.setPhone(phone);
        e.setIce(ice);
        if (active != null) e.setActive(active);
    }
}
