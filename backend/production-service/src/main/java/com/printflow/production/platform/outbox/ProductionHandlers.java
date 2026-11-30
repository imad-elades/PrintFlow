package com.printflow.production.platform.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.production.remote.RemoteServices;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Outbox deliveries of production-service. All target calls are idempotent (order transition to the same status, reserve/consume/release replays). */
public class ProductionHandlers {
    @Component
    public static class OrderTransition implements OutboxHandler {
        private final RemoteServices remote; private final ObjectMapper om = new ObjectMapper();
        public OrderTransition(RemoteServices remote) { this.remote = remote; }
        public String type() { return "ORDER_TRANSITION"; }
        public void handle(UUID orderId, String payload) {
            try { JsonNode n = om.readTree(payload); remote.orderTransition(orderId, n.get("to").asText(), n.get("comment").asText()); }
            catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("Bad payload", e); }
        }
    }
    @Component
    public static class Consume implements OutboxHandler {
        private final RemoteServices remote;
        public Consume(RemoteServices remote) { this.remote = remote; }
        public String type() { return "CONSUME_RESERVATION"; }
        public void handle(UUID reservationId, String payload) { remote.consumeReservation(reservationId); }
    }
    @Component
    public static class Release implements OutboxHandler {
        private final RemoteServices remote;
        public Release(RemoteServices remote) { this.remote = remote; }
        public String type() { return "RELEASE_RESERVATION"; }
        public void handle(UUID reservationId, String payload) { remote.releaseReservation(reservationId); }
    }
}
