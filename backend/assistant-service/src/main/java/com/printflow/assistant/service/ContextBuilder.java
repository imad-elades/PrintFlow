package com.printflow.assistant.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.printflow.assistant.security.BearerRelayClient;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Builds the factual context the model may use. Data is fetched with the CALLER's own bearer token, so the
 * existing role checks of every service apply: a role that cannot read a resource simply gets no section for it.
 */
@Component
public class ContextBuilder {
    private static final Logger log = LoggerFactory.getLogger(ContextBuilder.class);
    static final int SECTION_MAX = 1800;

    public static final String KNOWLEDGE = """
        PrintFlow = production management for a print shop (orders, artwork, production, stock, machines/IoT, quality).
        Roles: ADMIN, MANAGER, SALES, OPERATOR, WAREHOUSE, QUALITY, MAINTENANCE. Roles come from Keycloak and are checked in every service.
        Screens: Dashboard, Orders (3-step wizard to create), Quotes, Customers, Catalogue, Artworks, Production (orders and operations), My tasks (operator),
        Stocks, Movements, Quality (inspections, defects, Pareto), Machines and telemetry, Maintenance, Incidents, Wall screen, Assistant settings (admin).
        Business rules: RG01 a confirmed order needs a customer, at least one line, a positive quantity and specifications.
        RG02 no production launch without an approved artwork. RG03 a production order references the order by id only.
        RG04 stock reservations are traceable and available stock never goes negative. RG05 stock movements are history; a correction is a new adjustment.
        RG06 closing an operation needs a quantity. RG07 good plus rejected quantities must be consistent with the completed quantity.
        RG08 an order becomes READY only after production is closed and quality is validated. RG09 an operator is limited by role and assignment.
        RG10 telemetry is timestamped and tied to a known machine. RG11 every status change is historised with author and date. RG12 roles live in Keycloak and are enforced by the backend.
        Ctrl+K opens the command palette.""";

    private final BearerRelayClient relay;
    private final String order, production, inventory, iot;

    public ContextBuilder(BearerRelayClient relay,
                          @Value("${printflow.services.order:http://localhost:8083}") String order,
                          @Value("${printflow.services.production:http://localhost:8084}") String production,
                          @Value("${printflow.services.inventory:http://localhost:8085}") String inventory,
                          @Value("${printflow.services.iot:http://localhost:8086}") String iot) {
        this.relay = relay; this.order = order; this.production = production; this.inventory = inventory; this.iot = iot;
    }

    public record Built(String text, List<String> sources) {}

    public Built build(String question, String screen) {
        String q = (question == null ? "" : question).toLowerCase(Locale.ROOT);
        Map<String, String[]> wanted = new LinkedHashMap<>();
        wanted.put("Order statistics", new String[]{order, "/api/orders/stats"});
        wanted.put("Production statistics", new String[]{production, "/api/production-orders/stats"});
        wanted.put("Late production orders", new String[]{production, "/api/production-orders/late"});
        wanted.put("Stock alerts (low stock)", new String[]{inventory, "/api/stock-alerts"});
        wanted.put("Quality KPIs", new String[]{iot, "/api/quality/kpis"});
        if (has(q, "pareto", "defaut", "défaut", "defect", "عيب")) wanted.put("Quality Pareto (defects)", new String[]{iot, "/api/quality/pareto"});
        if (has(q, "machine", "oee", "panne", "offline", "telemetr", "télémétr", "ماكينة", "آلة")) wanted.put("Machines", new String[]{iot, "/api/machines?size=15"});
        if (has(q, "commande", "order", "طلب", "livraison", "retard", "late")) wanted.put("Latest orders", new String[]{order, "/api/orders?size=8&sort=createdAt,desc"});
        if (has(q, "stock", "matière", "material", "matiere", "papier", "encre", "مخزون")) wanted.put("Stock levels", new String[]{inventory, "/api/stocks?size=15"});
        if (has(q, "production", "opération", "operation", "إنتاج")) wanted.put("Production orders", new String[]{production, "/api/production-orders?size=8&sort=createdAt,desc"});

        StringBuilder sb = new StringBuilder("## Application knowledge\n").append(KNOWLEDGE).append("\n");
        if (screen != null && !screen.isBlank()) sb.append("\nThe user is currently on screen: ").append(screen.replaceAll("[^\\p{L}\\p{N} /_-]", "")).append("\n");
        List<String> sources = new ArrayList<>(List.of("Application knowledge"));
        List<String> unavailable = new ArrayList<>();
        for (var e : wanted.entrySet()) {
            try {
                JsonNode n = relay.get(e.getValue()[0], e.getValue()[1], JsonNode.class);
                String s = n == null ? "null" : n.toString();
                if (s.length() > SECTION_MAX) s = s.substring(0, SECTION_MAX) + "...[truncated]";
                sb.append("\n## ").append(e.getKey()).append(" (live data)\n").append(s).append("\n");
                sources.add(e.getKey());
            } catch (RuntimeException ex) {
                log.debug("context section {} unavailable: {}", e.getKey(), ex.getMessage());
                unavailable.add(e.getKey());
            }
        }
        if (!unavailable.isEmpty()) sb.append("\n## Not available to this user or temporarily unreachable\n").append(String.join(", ", unavailable)).append("\n");
        return new Built(sb.toString(), sources);
    }

    private static boolean has(String q, String... words) { for (String w : words) if (q.contains(w)) return true; return false; }
}
