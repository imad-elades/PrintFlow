package com.printflow.order.remote;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.printflow.order.security.BearerRelayClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Synchronous REST calls to the other services (MVP choice: REST first, events in phase 2). */
@Component
public class RemoteServices {
    @JsonIgnoreProperties(ignoreUnknown = true) public record CustomerView(UUID id, String displayName, Boolean active) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record VariantView(UUID id, UUID productId, String sku, BigDecimal extraPrice, Boolean active) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ProductView(UUID id, String name, BigDecimal basePrice, Boolean active) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ArtworkVersionView(UUID id, String status) {}
    public record ProductionOrderRequest(UUID orderId, String orderNumber, int plannedQuantity, LocalDate dueDate) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ProductionOrderView(UUID id, String status) {}

    private final BearerRelayClient http;
    private final String customerUrl, catalogUrl, productionUrl;

    public RemoteServices(BearerRelayClient http,
                          @Value("${printflow.services.customer-url}") String customerUrl,
                          @Value("${printflow.services.catalog-url}") String catalogUrl,
                          @Value("${printflow.services.production-url}") String productionUrl) {
        this.http = http; this.customerUrl = customerUrl; this.catalogUrl = catalogUrl; this.productionUrl = productionUrl;
    }

    public CustomerView customer(UUID id) { return http.get(customerUrl, "/api/customers/{id}", CustomerView.class, id); }
    public CustomerView currentCustomer() { return http.get(customerUrl, "/api/customers/me", CustomerView.class); }
    public VariantView variant(UUID id) { return http.get(catalogUrl, "/api/product-variants/{id}", VariantView.class, id); }
    public ProductView product(UUID id) { return http.get(catalogUrl, "/api/products/{id}", ProductView.class, id); }
    public ArtworkVersionView artworkVersion(UUID id) { return http.get(catalogUrl, "/api/artwork-versions/{id}", ArtworkVersionView.class, id); }
    public ProductionOrderView createProductionOrder(ProductionOrderRequest r) {
        return http.post(productionUrl, "/api/production-orders", r, ProductionOrderView.class);
    }
}
