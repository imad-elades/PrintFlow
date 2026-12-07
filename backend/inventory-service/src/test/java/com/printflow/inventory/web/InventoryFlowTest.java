package com.printflow.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InventoryFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", role.toLowerCase()));
    }

    JsonNode call(String url, String role, Object body, int expected) throws Exception {
        var b = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(as(role));
        if (body != null) b = b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        String res = mvc.perform(b).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }

    String material(String sku, int min) throws Exception {
        return call("/api/materials", "WAREHOUSE", Map.of("sku", sku, "name", sku, "category", "INK", "unit", "L", "minThreshold", min), 201).get("id").asText();
    }

    JsonNode stock(String materialId) throws Exception {
        JsonNode page = json.readTree(mvc.perform(get("/api/stocks").param("size", "200").with(as("WAREHOUSE"))).andReturn().getResponse().getContentAsString());
        for (JsonNode n : page.get("content")) if (n.get("materialId").asText().equals(materialId)) return n;
        throw new AssertionError("material not in stocks");
    }

    @Test void security() throws Exception {
        mvc.perform(get("/api/stocks")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/stocks").with(as("SALES"))).andExpect(status().isForbidden());
        call("/api/stock-movements", "PRODUCTION_MANAGER", Map.of("materialId", UUID.randomUUID(), "type", "RECEIPT", "quantity", 1), 403);
    }

    @Test void receiptIssueAndAdjustment() throws Exception {
        String m = material("INK-W-01", 5);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "RECEIPT", "quantity", 20, "reason", "delivery"), 201);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "ISSUE", "quantity", 25), 409);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "ISSUE", "quantity", 5), 201);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "ADJUSTMENT", "quantity", -2, "reason", "count"), 201);
        assertThat(stock(m).get("onHand").decimalValue()).isEqualByComparingTo("13");
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "RECEIPT", "quantity", -1), 400);
        mvc.perform(get("/api/stock-movements").param("materialId", m).with(as("MANAGER"))).andExpect(jsonPath("$.page.totalElements").value(3));   // RG05 history
    }

    @Test void reservationNeverGoesNegative_RG04() throws Exception {
        String m = material("FILM-01", 0);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "RECEIPT", "quantity", 10), 201);
        UUID po = UUID.randomUUID();
        JsonNode r1 = call("/api/reservations", "PRODUCTION_MANAGER", Map.of("materialId", m, "productionOrderId", po, "quantity", 6), 201);
        assertThat(r1.get("status").asText()).isEqualTo("RESERVED");
        call("/api/reservations", "PRODUCTION_MANAGER", Map.of("materialId", m, "productionOrderId", UUID.randomUUID(), "quantity", 6), 409);
        JsonNode part = call("/api/reservations", "PRODUCTION_MANAGER", Map.of("materialId", m, "productionOrderId", UUID.randomUUID(), "quantity", 6, "allowPartial", true), 201);
        assertThat(part.get("status").asText()).isEqualTo("PARTIALLY_RESERVED");
        assertThat(part.get("reservedQuantity").decimalValue()).isEqualByComparingTo("4");
        assertThat(stock(m).get("available").decimalValue()).isEqualByComparingTo("0");
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "ADJUSTMENT", "quantity", -1), 409);   // below reserved
        call("/api/reservations/" + r1.get("id").asText() + "/release", "WAREHOUSE", null, 200);
        call("/api/reservations/" + r1.get("id").asText() + "/release", "WAREHOUSE", null, 200);   // idempotent replay
        assertThat(stock(m).get("available").decimalValue()).isEqualByComparingTo("6");
    }

    @Test void consumeReducesOnHandAndLogsMovement() throws Exception {
        String m = material("POW-01", 0);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "RECEIPT", "quantity", 10), 201);
        JsonNode r = call("/api/reservations", "WAREHOUSE", Map.of("materialId", m, "productionOrderId", UUID.randomUUID(), "quantity", 3), 201);
        call("/api/reservations/" + r.get("id").asText() + "/consume", "WAREHOUSE", null, 200);
        JsonNode s = stock(m);
        assertThat(s.get("onHand").decimalValue()).isEqualByComparingTo("7");
        assertThat(s.get("reserved").decimalValue()).isEqualByComparingTo("0");
        call("/api/reservations/" + r.get("id").asText() + "/consume", "WAREHOUSE", null, 200);   // idempotent replay (outbox retries)
        mvc.perform(get("/api/stock-movements").param("materialId", m).param("type", "CONSUMPTION").with(as("MANAGER"))).andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test void lowStockAlert() throws Exception {
        String m = material("PKG-LOW", 10);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "RECEIPT", "quantity", 4), 201);
        String res = mvc.perform(get("/api/stock-alerts").with(as("MANAGER"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(res).contains("PKG-LOW");
    }

    @Test void concurrentReservationsCannotOversell() throws Exception {
        String m = material("CONC-01", 0);
        call("/api/stock-movements", "WAREHOUSE", Map.of("materialId", m, "type", "RECEIPT", "quantity", 5), 201);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger ok = new AtomicInteger();
        List<Future<?>> fs = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) fs.add(pool.submit(() -> {
            try {
                int st = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/reservations").with(as("WAREHOUSE")).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("materialId", m, "productionOrderId", UUID.randomUUID(), "quantity", 1)))).andReturn().getResponse().getStatus();
                if (st == 201) ok.incrementAndGet();
            } catch (Exception e) { throw new RuntimeException(e); }
        }));
        for (Future<?> f : fs) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(ok.get()).isEqualTo(5);
        assertThat(stock(m).get("available").decimalValue()).isEqualByComparingTo("0");
    }

    @Test void materialLookupByBarcodeAndSku() throws Exception {
        JsonNode created = call("/api/materials", "WAREHOUSE", Map.of("sku", "INK-QR-01", "barcode", "3760000123456", "name", "Cyan QR Ink", "category", "INK", "unit", "L", "minThreshold", 5), 201);
        assertThat(created.get("barcode").asText()).isEqualTo("3760000123456");

        mvc.perform(get("/api/materials/by-code/3760000123456").with(as("WAREHOUSE")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sku").value("INK-QR-01"))
            .andExpect(jsonPath("$.barcode").value("3760000123456"));

        mvc.perform(get("/api/materials/by-code/INK-QR-01").with(as("QUALITY")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.barcode").value("3760000123456"));

        mvc.perform(get("/api/materials/by-code/UNKNOWN-999").with(as("WAREHOUSE")))
            .andExpect(status().isNotFound());

        mvc.perform(get("/api/materials/by-code/3760000123456"))
            .andExpect(status().isUnauthorized());
    }
}
