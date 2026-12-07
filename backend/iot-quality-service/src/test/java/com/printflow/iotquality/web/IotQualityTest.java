package com.printflow.iotquality.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.iotquality.remote.OrderClient;
import com.printflow.iotquality.service.TelemetryIngestService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IotQualityTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TelemetryIngestService ingest;
    @MockBean OrderClient orders;

    static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", role.toLowerCase()));
    }

    JsonNode call(String url, String role, Object body, int expected) throws Exception {
        var b = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(as(role));
        if (body != null) b = b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        String res = mvc.perform(b).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }

    String machine(String code) throws Exception {
        return call("/api/machines", "MAINTENANCE", Map.of("code", code, "name", "Machine " + code, "type", "DTF"), 201).get("id").asText();
    }

    @Test void telemetryMetricsAreStoredCleanedAndReturned() throws Exception {
        String id = machine("M-DTF-77");
        String topic = "printflow/machines/M-DTF-77/telemetry";
        assertThat(ingest.ingest(topic, "{\"status\":\"RUNNING\",\"temperature\":55.0,\"counter\":5,\"metrics\":{\"inkC\":81.5,\"powerKw\":1.25,\"bad name!\":3,\"text\":\"x\"}}")).isTrue();
        JsonNode t = json.readTree(mvc.perform(get("/api/machines/" + id + "/telemetry/latest").with(as("OPERATOR"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(t.get("metrics").get("inkC").asDouble()).isEqualTo(81.5);
        assertThat(t.get("metrics").get("powerKw").asDouble()).isEqualTo(1.25);
        assertThat(t.get("metrics").has("bad name!")).isFalse();
        assertThat(t.get("metrics").size()).isEqualTo(2);
    }

    @Test void security() throws Exception {
        mvc.perform(get("/api/machines")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/machines").with(as("SALES"))).andExpect(status().isForbidden());
        call("/api/machines", "OPERATOR", Map.of("code", "X", "name", "X"), 403);
    }

    @Test void mqttMessageIsParsedPersistedAndRaisesEvents() throws Exception {
        String id = machine("M-DTF-01");
        String topic = "printflow/machines/M-DTF-01/telemetry";
        assertThat(ingest.ingest(topic, "{\"machineCode\":\"M-DTF-01\",\"timestamp\":\"2026-11-30T08:00:00Z\",\"status\":\"RUNNING\",\"temperature\":62.5,\"counter\":120,\"speed\":1.2,\"cycleTimeSeconds\":31.5}")).isTrue();
        assertThat(ingest.ingest(topic, "{\"timestamp\":\"2026-11-30T08:00:10Z\",\"status\":\"ERROR\",\"temperature\":95.0,\"counter\":121}")).isTrue();
        mvc.perform(get("/api/machines/" + id + "/telemetry/latest").with(as("OPERATOR"))).andExpect(jsonPath("$.status").value("ERROR")).andExpect(jsonPath("$.counter").value(121));
        mvc.perform(get("/api/telemetry").param("machineId", id).with(as("MANAGER"))).andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(get("/api/machines/" + id).with(as("MANAGER"))).andExpect(jsonPath("$.status").value("ERROR")).andExpect(jsonPath("$.lastSeenAt").exists());
        String ev = mvc.perform(get("/api/machine-events").param("machineId", id).param("type", "ALARM").with(as("MAINTENANCE"))).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(ev).get("page").get("totalElements").asInt()).isEqualTo(1);
    }

    @Test void overheatThresholdDependsOnMachineType() throws Exception {
        String id = call("/api/machines", "MAINTENANCE", Map.of("code", "M-DRY-T", "name", "Dryer T", "type", "DRYER"), 201).get("id").asText();
        String topic = "printflow/machines/M-DRY-T/telemetry";
        // a dryer at its nominal 160 C is normal: no OVERHEAT event
        assertThat(ingest.ingest(topic, "{\"timestamp\":\"2026-11-30T09:00:00Z\",\"status\":\"RUNNING\",\"temperature\":160.0,\"counter\":1}")).isTrue();
        String ev = mvc.perform(get("/api/machine-events").param("machineId", id).param("type", "OVERHEAT").with(as("MAINTENANCE"))).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(ev).get("page").get("totalElements").asInt()).isEqualTo(0);
        // above nominal x 1.25 = 200 C it is a real overheat
        assertThat(ingest.ingest(topic, "{\"timestamp\":\"2026-11-30T09:00:10Z\",\"status\":\"RUNNING\",\"temperature\":215.0,\"counter\":2}")).isTrue();
        ev = mvc.perform(get("/api/machine-events").param("machineId", id).param("type", "OVERHEAT").with(as("MAINTENANCE"))).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(ev).get("page").get("totalElements").asInt()).isEqualTo(1);
    }

    @Test void badOrUnknownTelemetryIsDropped_RG10() {
        assertThat(ingest.ingest("printflow/machines/NOPE/telemetry", "{\"status\":\"RUNNING\"}")).isFalse();
        assertThat(ingest.ingest("printflow/machines/NOPE/telemetry", "not json")).isFalse();
        assertThat(ingest.ingest("other/topic", "{\"status\":\"RUNNING\"}")).isFalse();
    }

    @Test void httpTelemetryPush() throws Exception {
        String id = machine("M-HTTP-01");
        call("/api/telemetry", "MAINTENANCE", Map.of("machineId", id, "status", "RUNNING", "temperature", 40.0, "counter", 5), 202);
        mvc.perform(get("/api/machines/" + id + "/telemetry/latest").with(as("OPERATOR"))).andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test void passedInspectionReleasesOrder_RG08() throws Exception {
        UUID order = UUID.randomUUID(), po = UUID.randomUUID();
        JsonNode r = call("/api/quality-inspections", "QUALITY", Map.of("productionOrderId", po, "orderId", order, "inspectedQuantity", 100, "defectQuantity", 2, "result", "PASSED",
            "defects", List.of(Map.of("defectType", "Tache encre", "quantity", 2))), 201);
        assertThat(r.get("orderUpdated").asBoolean()).isTrue();
        assertThat(r.get("inspection").get("inspector").asText()).isEqualTo("quality");
        verify(orders).transition(eq(order), eq("READY"), any());
        mvc.perform(get("/api/defects").param("inspectionId", r.get("inspection").get("id").asText()).with(as("QUALITY"))).andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test void failedInspectionDoesNotTouchOrderAndReworkSendsBack() throws Exception {
        UUID order = UUID.randomUUID();
        call("/api/quality-inspections", "QUALITY", Map.of("productionOrderId", UUID.randomUUID(), "orderId", order, "inspectedQuantity", 10, "defectQuantity", 8, "result", "FAILED"), 201);
        verify(orders, never()).transition(eq(order), any(), any());
        call("/api/quality-inspections", "QUALITY", Map.of("productionOrderId", UUID.randomUUID(), "orderId", order, "inspectedQuantity", 10, "defectQuantity", 3, "result", "REWORK_REQUIRED"), 201);
        verify(orders).transition(eq(order), eq("IN_PRODUCTION"), any());
    }

    @Test void inspectionValidation() throws Exception {
        call("/api/quality-inspections", "QUALITY", Map.of("productionOrderId", UUID.randomUUID(), "inspectedQuantity", 5, "defectQuantity", 9, "result", "FAILED"), 400);
        call("/api/quality-inspections", "QUALITY", Map.of("productionOrderId", UUID.randomUUID(), "inspectedQuantity", 5, "defectQuantity", 0, "result", "PENDING"), 400);
        call("/api/quality-inspections", "OPERATOR", Map.of("productionOrderId", UUID.randomUUID(), "inspectedQuantity", 5, "defectQuantity", 0, "result", "PASSED"), 403);
    }

    @Test void orderServiceDownKeepsInspection() throws Exception {
        doThrow(new com.printflow.iotquality.web.error.RemoteServiceException("down", null)).when(orders).transition(any(), any(), any());
        JsonNode r = call("/api/quality-inspections", "QUALITY", Map.of("productionOrderId", UUID.randomUUID(), "orderId", UUID.randomUUID(), "inspectedQuantity", 5, "defectQuantity", 0, "result", "PASSED"), 201);
        assertThat(r.get("orderUpdated").asBoolean()).isFalse();
    }

    @Test void maintenanceAndKpis() throws Exception {
        String id = machine("M-MAINT-01");
        JsonNode m = call("/api/maintenance-orders", "OPERATOR", Map.of("machineId", id, "title", "Buse bouchee", "priority", "HIGH"), 201);
        assertThat(m.get("requestedBy").asText()).isEqualTo("operator");
        call("/api/maintenance-orders/" + m.get("id").asText() + "/status", "OPERATOR", Map.of("status", "DONE"), 403);
        JsonNode done = call("/api/maintenance-orders/" + m.get("id").asText() + "/status", "MAINTENANCE", Map.of("status", "DONE"), 200);
        assertThat(done.get("closedAt").isNull()).isFalse();
        call("/api/maintenance-orders/" + m.get("id").asText() + "/status", "MAINTENANCE", Map.of("status", "OPEN"), 409);
        mvc.perform(get("/api/quality/kpis").with(as("MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.conformityRate").isNumber()).andExpect(jsonPath("$.machinesByStatus.IDLE").isNumber());
    }

    @Test void latestTelemetryReturnsOneNewestRowPerMachine_B2_B5() throws Exception {
        String a = machine("M-LAT-A"), b = machine("M-LAT-B");
        call("/api/telemetry", "MAINTENANCE", Map.of("machineId", a, "status", "RUNNING", "temperature", 40.0, "counter", 1), 202);
        call("/api/telemetry", "MAINTENANCE", Map.of("machineId", b, "status", "IDLE", "temperature", 20.0, "counter", 1), 202);
        call("/api/telemetry", "MAINTENANCE", Map.of("machineId", a, "status", "ERROR", "temperature", 45.0, "counter", 2), 202);
        JsonNode r = json.readTree(mvc.perform(get("/api/telemetry/latest").with(as("MANAGER"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        int forA = 0, forB = 0; String statusA = "";
        for (JsonNode t : r.get("content")) {
            if (t.get("machineId").asText().equals(a)) { forA++; statusA = t.get("status").asText(); }
            if (t.get("machineId").asText().equals(b)) forB++;
        }
        assertThat(forA).isEqualTo(1); assertThat(forB).isEqualTo(1); assertThat(statusA).isEqualTo("ERROR");
        mvc.perform(get("/api/telemetry/latest").with(as("CUSTOMER"))).andExpect(status().isForbidden());
        // KPI aggregates: machine counts per status add up to the number of machines
        JsonNode k = json.readTree(mvc.perform(get("/api/quality/kpis").with(as("MANAGER"))).andReturn().getResponse().getContentAsString());
        long sum = 0; for (JsonNode v : k.get("machinesByStatus")) sum += v.asLong();
        long total = json.readTree(mvc.perform(get("/api/machines").param("size", "200").with(as("MANAGER"))).andReturn().getResponse().getContentAsString()).get("content").size();
        assertThat(sum).isEqualTo(total);
    }
}
