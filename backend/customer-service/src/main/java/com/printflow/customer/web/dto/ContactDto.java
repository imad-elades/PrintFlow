package com.printflow.customer.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.customer.domain.*;
import jakarta.validation.constraints.*;

public record ContactDto(UUID id, UUID customerId, String fullName, String email, String phone, String position, Instant createdAt, Instant updatedAt) {
    public static ContactDto from(Contact e) { return new ContactDto(e.getId(), e.getCustomerId(), e.getFullName(), e.getEmail(), e.getPhone(), e.getPosition(), e.getCreatedAt(), e.getUpdatedAt()); }
}
