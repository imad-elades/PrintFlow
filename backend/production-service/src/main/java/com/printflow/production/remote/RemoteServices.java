package com.printflow.production.remote;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.printflow.production.security.BearerRelayClient;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RemoteServices {
    public record TransitionRequest(String toStatus, String comment) {}
    public record ReservationRequest(UUID materialId, UUID productionOrderId, BigDecimal quantity) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ReservationView(UUID id, String status) {}

    private final BearerRelayClient http;
    private final String orderUrl, inventoryUrl;

    public RemoteServices(BearerRelayClient http, @Value("${printflow.services.order-url}") String orderUrl,
                          @Value("${printflow.services.inventory-url}") String inventoryUrl) {
        this.http = http; this.orderUrl = orderUrl; this.inventoryUrl = inventoryUrl;
    }

    public void orderTransition(UUID orderId, String toStatus, String comment) {
        http.post(orderUrl, "/api/orders/{id}/transition", new TransitionRequest(toStatus, comment), Void.class, orderId);
    }
    public ReservationView reserve(ReservationRequest r) { return http.post(inventoryUrl, "/api/reservations", r, ReservationView.class); }
    public void releaseReservation(UUID id) { http.post(inventoryUrl, "/api/reservations/{id}/release", null, Void.class, id); }
    public void consumeReservation(UUID id) { http.post(inventoryUrl, "/api/reservations/{id}/consume", null, Void.class, id); }
}
