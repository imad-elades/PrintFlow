package com.printflow.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.printflow.notification.security.BearerRelayClient;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Turns facts from the other PrintFlow services into notifications. Polls with the service-account token
 * (ROLE_SERVICE has read access on the endpoints used here). Every notification has a dedup key, so a fact is announced once.
 * A failing source never stops the others.
 */
@Component
public class SourceWatcher {
    private static final Logger log = LoggerFactory.getLogger(SourceWatcher.class);
    private final BearerRelayClient http; private final NotificationStore store;
    private final String order, production, inventory, iot; private final boolean enabled; private final int retentionDays;
    private volatile String lastStatus = "never run";

    public SourceWatcher(BearerRelayClient http, NotificationStore store,
                         @Value("${printflow.services.order}") String order, @Value("${printflow.services.production}") String production,
                         @Value("${printflow.services.inventory}") String inventory, @Value("${printflow.services.iot}") String iot,
                         @Value("${notification.watcher.enabled:true}") boolean enabled, @Value("${notification.retention-days:60}") int retentionDays) {
        this.http = http; this.store = store; this.order = order; this.production = production; this.inventory = inventory; this.iot = iot;
        this.enabled = enabled; this.retentionDays = retentionDays;
    }

    public String lastStatus() { return lastStatus; }

    @Scheduled(initialDelayString = "${notification.watcher.interval-ms:20000}", fixedDelayString = "${notification.watcher.interval-ms:20000}")
    public void tick() {
        if (!enabled) return;
        StringBuilder st = new StringBuilder();
        BearerRelayClient.asSystem(() -> {
            run("machine-events", st, this::machineEvents); run("stock-alerts", st, this::stockAlerts); run("late-production", st, this::lateProduction);
            run("orders", st, this::orders); run("inspections", st, this::inspections);
        });
        store.purgeOlderThan(System.currentTimeMillis() - retentionDays * 86_400_000L);
        lastStatus = st.toString().isBlank() ? "ok" : st.toString();
    }

    private void run(String name, StringBuilder st, Runnable r) {
        try { r.run(); } catch (RuntimeException e) { log.warn("watcher {} failed: {}", name, e.getMessage()); st.append(name).append(": ").append(e.getMessage()).append("; "); }
    }

    private static Iterable<JsonNode> rows(JsonNode n) { return n == null ? java.util.List.of() : n.has("content") ? n.get("content") : n; }
    private static boolean recent(JsonNode n, String field, long hours) {
        if (!n.hasNonNull(field)) return false;
        try { return Instant.parse(n.get(field).asText()).isAfter(Instant.now().minusSeconds(hours * 3600)); } catch (RuntimeException e) { return false; }
    }
    private void both(String role1, String role2, String type, String sev, String title, String body, String link, String src, String key) {
        store.publish(null, role1, type, sev, title, body, link, src, key);
        if (role2 != null) store.publish(null, role2, type, sev, title, body, link, src, key);
    }

    void machineEvents() {
        for (JsonNode e : rows(http.get(iot, "/api/machine-events?size=40", JsonNode.class))) {
            String sev = e.path("severity").asText();
            if ((sev.equals("WARNING") || sev.equals("CRITICAL")) && recent(e, "occurredAt", 6)) {
                both("MAINTENANCE", "PRODUCTION_MANAGER", "MACHINE_ALARM", sev, "Alerte machine", e.path("message").asText("Événement machine"), "/machines", "iot-quality-service", "mevt:" + e.path("id").asText());
            }
        }
    }

    void stockAlerts() {
        for (JsonNode s : rows(http.get(inventory, "/api/stock-alerts", JsonNode.class))) {
            String key = "stock:" + s.path("materialId").asText() + ":" + s.path("onHand").asText();
            both("WAREHOUSE", "MANAGER", "STOCK_LOW", "WARNING", "Stock bas: " + s.path("name").asText(),
                s.path("name").asText() + " (" + s.path("sku").asText() + "): " + s.path("onHand").asText() + " " + s.path("unit").asText() + " en stock, seuil " + s.path("minThreshold").asText() + ".", "/stocks", "inventory-service", key);
        }
    }

    void lateProduction() {
        for (JsonNode p : rows(http.get(production, "/api/production-orders/late", JsonNode.class))) {
            both("PRODUCTION_MANAGER", "MANAGER", "PRODUCTION_LATE", "WARNING", "OF en retard: " + p.path("reference").asText(),
                "Échéance " + p.path("dueDate").asText() + ", statut " + p.path("status").asText() + ".", "/production/" + p.path("id").asText(), "production-service", "late:" + p.path("id").asText() + ":" + p.path("dueDate").asText());
        }
    }

    void orders() {
        for (JsonNode o : rows(http.get(order, "/api/orders?size=30&sort=updatedAt,desc", JsonNode.class))) {
            String st = o.path("status").asText(); String num = o.path("orderNumber").asText(); String link = "/orders/" + o.path("id").asText();
            if (!recent(o, "updatedAt", 6)) continue;
            String key = "order:" + o.path("id").asText() + ":" + st;
            switch (st) {
                case "CONFIRMED" -> both("PRODUCTION_MANAGER", "SALES", "ORDER_CONFIRMED", "INFO", "Commande confirmée " + num, "Montant " + o.path("totalAmount").asText() + " MAD.", link, "order-service", key);
                case "READY" -> both("SALES", null, "ORDER_READY", "SUCCESS", "Commande prête " + num, "La commande peut être expédiée.", link, "order-service", key);
                case "CANCELLED" -> both("SALES", "PRODUCTION_MANAGER", "ORDER_CANCELLED", "WARNING", "Commande annulée " + num, "Vérifier l'OF lié.", link, "order-service", key);
                default -> { }
            }
        }
    }

    void inspections() {
        for (JsonNode q : rows(http.get(iot, "/api/quality-inspections?result=FAILED&size=20", JsonNode.class))) {
            if (!recent(q, "inspectedAt", 6)) continue;
            both("QUALITY", "PRODUCTION_MANAGER", "QUALITY_FAILED", "CRITICAL", "Contrôle qualité échoué",
                q.path("defectQuantity").asText() + " défauts sur " + q.path("inspectedQuantity").asText() + " pièces.", "/quality", "iot-quality-service", "qi:" + q.path("id").asText());
        }
    }
}
