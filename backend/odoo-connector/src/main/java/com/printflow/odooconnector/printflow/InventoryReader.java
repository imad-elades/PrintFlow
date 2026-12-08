package com.printflow.odooconnector.printflow;

import com.printflow.odooconnector.printflow.PrintFlowModel.Page;
import com.printflow.odooconnector.printflow.PrintFlowModel.StockAlert;
import com.printflow.odooconnector.printflow.PrintFlowModel.StockMovement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read-only access to PrintFlow's inventory-service for flow F3 (stock alerts -> purchase requests in Odoo).
 * Always uses the PrintFlow service account: ROLE_SERVICE may already read stock (measured, CADRAGE §7 Q3) while the
 * bot user (ROLE_SALES) may not, and the connector asks for no extra role.
 */
@Component
public class InventoryReader {

    private static final ParameterizedTypeReference<List<StockAlert>> ALERTS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Page<StockMovement>> MOVEMENT_PAGE = new ParameterizedTypeReference<>() {};

    private final String inventory;
    private final PrintFlowHttp http;

    @Autowired   // two constructors: the other one takes a given token source, for tests
    public InventoryReader(PrintFlowProperties props, RestClient.Builder builder) {
        this(props, KeycloakTokenSource.serviceAccount(props, builder), builder);
    }

    InventoryReader(PrintFlowProperties props, PrintFlowTokenSource tokens, RestClient.Builder builder) {
        this.inventory = props.services().inventory();
        this.http = new PrintFlowHttp(tokens, builder);
    }

    /** Active materials at or under their minimum threshold (computed by inventory-service). */
    public List<StockAlert> stockAlerts() {
        List<StockAlert> alerts = http.get(inventory + "/api/stock-alerts", ALERTS);
        return alerts == null ? List.of() : alerts;
    }

    /** When goods were last received for this material (latest RECEIPT movement), or null if never. */
    public Instant lastReceipt(UUID materialId) {
        Page<StockMovement> p = http.get(inventory + "/api/stock-movements?materialId=" + materialId
                + "&type=RECEIPT&sort=createdAt,desc&size=1", MOVEMENT_PAGE);
        return p == null || p.content() == null || p.content().isEmpty() ? null : p.content().get(0).createdAt();
    }
}
