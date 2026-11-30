package com.printflow.iotquality.remote;

import com.printflow.iotquality.security.BearerRelayClient;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OrderClient {
    public record TransitionRequest(String toStatus, String comment) {}
    private final BearerRelayClient http;
    private final String orderUrl;
    public OrderClient(BearerRelayClient http, @Value("${printflow.services.order-url}") String orderUrl) { this.http = http; this.orderUrl = orderUrl; }

    public void transition(UUID orderId, String toStatus, String comment) {
        http.post(orderUrl, "/api/orders/{id}/transition", new TransitionRequest(toStatus, comment), Void.class, orderId);
    }
}
