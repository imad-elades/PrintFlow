package com.printflow.customer.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.customer.domain.*;
import jakarta.validation.constraints.*;

public record AddressRequest(@NotNull UUID customerId, @Size(max = 255) String label, @NotBlank @Size(max = 255) String street, @NotBlank @Size(max = 255) String city, @Size(max = 20) String postalCode, @NotBlank @Size(max = 255) String country, Boolean billing) {
    public void applyTo(Address e) {
        e.setCustomerId(customerId);
        e.setLabel(label);
        e.setStreet(street);
        e.setCity(city);
        e.setPostalCode(postalCode);
        e.setCountry(country);
        if (billing != null) e.setBilling(billing);
    }
}
