package com.printflow.customer.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.customer.domain.*;
import jakarta.validation.constraints.*;

public record AddressDto(UUID id, UUID customerId, String label, String street, String city, String postalCode, String country, Boolean billing, Instant createdAt, Instant updatedAt) {
    public static AddressDto from(Address e) { return new AddressDto(e.getId(), e.getCustomerId(), e.getLabel(), e.getStreet(), e.getCity(), e.getPostalCode(), e.getCountry(), e.getBilling(), e.getCreatedAt(), e.getUpdatedAt()); }
}
