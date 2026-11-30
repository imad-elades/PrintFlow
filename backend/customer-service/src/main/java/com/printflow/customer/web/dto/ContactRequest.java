package com.printflow.customer.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.customer.domain.*;
import jakarta.validation.constraints.*;

public record ContactRequest(@NotNull UUID customerId, @NotBlank @Size(max = 255) String fullName, @Size(max = 255) String email, @Size(max = 40) String phone, @Size(max = 255) String position) {
    public void applyTo(Contact e) {
        e.setCustomerId(customerId);
        e.setFullName(fullName);
        e.setEmail(email);
        e.setPhone(phone);
        e.setPosition(position);
    }
}
