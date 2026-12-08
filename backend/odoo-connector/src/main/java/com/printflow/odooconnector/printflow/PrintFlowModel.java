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

    /**
     * GET /api/customers/{id} (customer-service CustomerDto). ICE = Moroccan company identifier.
     * billingAddress is not in that JSON: the reader adds it from GET /api/addresses (null when the customer has none).
     */
    public record Customer(UUID id, String customerCode, String type, String displayName,
                           String email, String phone, String ice, Address billingAddress) {

        public Customer withBillingAddress(Address address) {
            return new Customer(id, customerCode, type, displayName, email, phone, ice, address);
        }
    }

    /** One item of GET /api/addresses?customerId= (customer-service AddressDto); billing = the address to invoice. */
    public record Address(String label, String street, String postalCode, String city, String country, Boolean billing) {}

    /**
     * One item of GET /api/stock-alerts (inventory-service StockView): an active material whose available quantity
     * (on hand - reserved) is at or under its minimum threshold. Quantities are in the material's unit.
     */
    public record StockAlert(UUID materialId, String sku, String name, String unit, BigDecimal onHand,
                             BigDecimal reserved, BigDecimal available, BigDecimal minThreshold) {}

    /** One item of GET /api/stock-movements (inventory-service StockMovementDto); type RECEIPT = goods received. */
    public record StockMovement(UUID materialId, String type, BigDecimal quantity, Instant createdAt) {}

    /** Spring Data page as serialised by the services: {content: [...], page: {number, totalPages, ...}}. */
    record Page<T>(List<T> content, PageInfo page) {}

    record PageInfo(int size, int number, long totalElements, int totalPages) {}
}
