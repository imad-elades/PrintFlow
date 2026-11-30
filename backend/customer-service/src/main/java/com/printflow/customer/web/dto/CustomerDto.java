package com.printflow.customer.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.customer.domain.*;
import jakarta.validation.constraints.*;

public record CustomerDto(UUID id, String customerCode, CustomerType type, String displayName, String email, String phone, String ice, Boolean active, Instant createdAt, Instant updatedAt) {
    public static CustomerDto from(Customer e) { return new CustomerDto(e.getId(), e.getCustomerCode(), e.getType(), e.getDisplayName(), e.getEmail(), e.getPhone(), e.getIce(), e.getActive(), e.getCreatedAt(), e.getUpdatedAt()); }
}
