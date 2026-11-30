package com.printflow.order.platform.outbox;

import com.printflow.order.service.OrderService;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Component
public class LinkProductionHandler implements OutboxHandler {
    private final OrderService orders;
    public LinkProductionHandler(@Lazy OrderService orders) { this.orders = orders; }
    public String type() { return "LINK_PRODUCTION"; }
    public void handle(UUID orderId, String payload) { orders.linkProductionOrThrow(orderId); }
}
