package com.printflow.odooconnector.printflow;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The few PrintFlow fields the connector needs, copied from the services' JSON (unknown fields are ignored).
 * PrintFlow stays the owner of these data (CADRAGE §3): the connector only reads them.
 */
public final class PrintFlowModel {

    private PrintFlowModel() {}

    /** GET /api/orders?status=DELIVERED (order-service SalesOrderDto). */
    public record OrderSummary(UUID id, String orderNumber, UUID customerId, String status,
                               BigDecimal totalAmount, Instant updatedAt) {}

    /** One line of GET /api/orders/{id} (order-service OrderItemDto). */
    public record OrderLine(UUID productVariantId, String description, Integer quantity, BigDecimal unitPrice) {}

    /** GET /api/orders/{id} = {order, items, ...}. */
    public record OrderDetail(OrderSummary order, List<OrderLine> items) {}

    /** GET /api/customers/{id} (customer-service CustomerDto). ICE = Moroccan company identifier. */
    public record Customer(UUID id, String customerCode, String type, String displayName,
                           String email, String phone, String ice) {}

    /** Spring Data page as serialised by the services: {content: [...], page: {number, totalPages, ...}}. */
    record Page<T>(List<T> content, PageInfo page) {}

    record PageInfo(int size, int number, long totalElements, int totalPages) {}
}
