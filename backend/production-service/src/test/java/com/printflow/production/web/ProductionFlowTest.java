package com.printflow.production.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.production.remote.RemoteServices;
import com.printflow.production.web.error.ConflictException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
class ProductionFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean RemoteServices remote;

    static RequestPostProcessor as(String role, String user) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", user));
    }

    JsonNode call(String method, String url, String role, String user, Object body, int expected) throws Exception {
        var b = switch (method) { case "GET" -> get(url); case "PUT" -> put(url); default -> org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url); };
        b = b.with(as(role, user));
        if (body != null) b = b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        String res = mvc.perform(b).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }
    JsonNode post(String url, String role, Object body, int expected) throws Exception { return call("POST", url, role, role.toLowerCase(), body, expected); }

    UUID newPo(int qty, LocalDate due) throws Exception {
        Map<String, Object> req = new java.util.HashMap<>(Map.of("orderId", UUID.randomUUID(), "orderNumber", "PF-T", "plannedQuantity", qty));
        if (due != null) req.put("dueDate", due.toString());
        return UUID.fromString(post("/api/production-orders", "PRODUCTION_MANAGER", req, 201).get("id").asText());
    }

    @BeforeEach void stubs() {
        when(remote.reserve(any())).thenAnswer(i -> new RemoteServices.ReservationView(UUID.randomUUID(), "RESERVED"));
    }

    @Test void security() throws Exception {
        mvc.perform(get("/api/production-orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/production-orders").with(as("CUSTOMER", "c"))).andExpect(status().isForbidden());
        call("POST", "/api/production-orders/" + UUID.randomUUID() + "/release", "OPERATOR", "op", null, 403);
    }

    @Test void creationIsIdempotentAndBuildsOperations() throws Exception {
        UUID orderId = UUID.randomUUID();
        Map<String, Object> req = Map.of("orderId", orderId, "orderNumber", "PF-1", "plannedQuantity", 50);
        JsonNode first = post("/api/production-orders", "SALES", req, 201);
        JsonNode second = post("/api/production-orders", "SALES", req, 200);
        assertThat(second.get("id").asText()).isEqualTo(first.get("id").asText());
        JsonNode d = call("GET", "/api/production-orders/" + first.get("id").asText(), "MANAGER", "m", null, 200);
        assertThat(d.get("operations").size()).isEqualTo(5);
        assertThat(d.get("operations").get(0).get("status").asText()).isEqualTo("READY");
        assertThat(d.get("operations").get(1).get("status").asText()).isEqualTo("PENDING");
        assertThat(d.get("order").get("status").asText()).isEqualTo("PLANNED");
    }

    @Test void fullProductionFlowNotifiesOrderAndConsumesStock() throws Exception {
        UUID po = newPo(100, null);
        UUID mat = UUID.randomUUID();
        call("PUT", "/api/production-orders/" + po + "/requirements", "PRODUCTION_MANAGER", "pm", Map.of("items", List.of(Map.of("materialId", mat, "quantity", 100))), 200);
        JsonNode rel = post("/api/production-orders/" + po + "/release", "PRODUCTION_MANAGER", null, 200);
        assertThat(rel.get("order").get("status").asText()).isEqualTo("RELEASED");
        assertThat(rel.get("requirements").get(0).get("reservationId").isNull()).isFalse();
        post("/api/production-orders/" + po + "/release", "PRODUCTION_MANAGER", null, 409);
        JsonNode started = post("/api/production-orders/" + po + "/start", "PRODUCTION_MANAGER", null, 200);
        assertThat(started.get("order").get("status").asText()).isEqualTo("IN_PROGRESS");
        UUID orderId = UUID.fromString(started.get("order").get("orderId").asText());
        verify(remote).orderTransition(eq(orderId), eq("IN_PRODUCTION"), any());

        List<JsonNode> ops = new java.util.ArrayList<>();
        started.get("operations").forEach(ops::add);
        int flow = 100;
        for (int i = 0; i < ops.size(); i++) {
            String opId = ops.get(i).get("id").asText();
            call("PUT", "/api/production-operations/" + opId + "/assignment", "PRODUCTION_MANAGER", "pm", Map.of("assignedTo", "operator1"), 200);
            call("POST", "/api/production-operations/" + opId + "/start", "OPERATOR", "operator1", null, 200);
            int rejected = i == 1 ? 4 : 0;
            if (i == 2) {
                JsonNode mine = call("GET", "/api/production-operations/mine", "OPERATOR", "operator1", null, 200);
                assertThat(mine.get(0).get("availableQuantity").asInt()).isEqualTo(96);
                call("POST", "/api/production-operations/" + opId + "/complete", "OPERATOR", "operator1",
                    Map.of("completedQuantity", 100, "goodQuantity", 100, "rejectedQuantity", 0), 409);   // RG11: only 96 good pieces left after the printing rejects
            }
            call("POST", "/api/production-operations/" + opId + "/complete", "OPERATOR", "operator1",
                Map.of("completedQuantity", flow, "goodQuantity", flow - rejected, "rejectedQuantity", rejected), 200);
            flow -= rejected;
        }
        JsonNode end = call("GET", "/api/production-orders/" + po, "MANAGER", "m", null, 200);
        assertThat(end.get("order").get("status").asText()).isEqualTo("COMPLETED");
        assertThat(end.get("order").get("rejectedQuantity").asInt()).isEqualTo(4);
        assertThat(end.get("order").get("goodQuantity").asInt()).isEqualTo(96);   // good + rejected == planned (100)
        verify(remote).consumeReservation(any());
        verify(remote).orderTransition(eq(orderId), eq("QUALITY_CHECK"), any());
    }

    @Test void operatorRulesRG06_RG07_RG09() throws Exception {
        UUID po = newPo(10, null);
        post("/api/production-orders/" + po + "/release", "PRODUCTION_MANAGER", null, 200);
        JsonNode s = post("/api/production-orders/" + po + "/start", "PRODUCTION_MANAGER", null, 200);
        String op1 = s.get("operations").get(0).get("id").asText();
        String op2 = s.get("operations").get(1).get("id").asText();
        call("PUT", "/api/production-operations/" + op1 + "/assignment", "PRODUCTION_MANAGER", "pm", Map.of("assignedTo", "alice"), 200);
        call("POST", "/api/production-operations/" + op1 + "/start", "OPERATOR", "bob", null, 403);                       // RG09 not assigned
        call("POST", "/api/production-operations/" + op2 + "/start", "PRODUCTION_MANAGER", "pm", null, 409);              // PENDING, not READY
        call("POST", "/api/production-operations/" + op1 + "/start", "OPERATOR", "alice", null, 200);
        call("POST", "/api/production-operations/" + op1 + "/complete", "OPERATOR", "alice", Map.of("completedQuantity", 0, "goodQuantity", 0, "rejectedQuantity", 0), 400);   // RG06
        call("POST", "/api/production-operations/" + op1 + "/complete", "OPERATOR", "alice", Map.of("completedQuantity", 10, "goodQuantity", 8, "rejectedQuantity", 1), 400);  // RG07
        call("POST", "/api/production-operations/" + op1 + "/complete", "OPERATOR", "bob", Map.of("completedQuantity", 10, "goodQuantity", 10, "rejectedQuantity", 0), 403);
        call("POST", "/api/production-operations/" + op1 + "/complete", "OPERATOR", "alice", Map.of("completedQuantity", 10, "goodQuantity", 9, "rejectedQuantity", 1), 200);
        JsonNode mine = call("GET", "/api/production-operations/mine", "OPERATOR", "alice", null, 200);
        assertThat(mine.size()).isEqualTo(0);
    }

    @Test void insufficientStockBlocksReleaseAndRollsBack() throws Exception {
        UUID po = newPo(10, null);
        UUID m1 = UUID.randomUUID(), m2 = UUID.randomUUID();
        UUID r1 = UUID.randomUUID();
        when(remote.reserve(argThat(r -> r != null && r.materialId().equals(m1)))).thenReturn(new RemoteServices.ReservationView(r1, "RESERVED"));
        when(remote.reserve(argThat(r -> r != null && r.materialId().equals(m2)))).thenThrow(new ConflictException("not enough"));
        call("PUT", "/api/production-orders/" + po + "/requirements", "PRODUCTION_MANAGER", "pm",
            Map.of("items", List.of(Map.of("materialId", m1, "quantity", 5), Map.of("materialId", m2, "quantity", 5))), 200);
        post("/api/production-orders/" + po + "/release", "PRODUCTION_MANAGER", null, 409);
        verify(remote).releaseReservation(r1);
        JsonNode d = call("GET", "/api/production-orders/" + po, "MANAGER", "m", null, 200);
        assertThat(d.get("order").get("status").asText()).isEqualTo("PLANNED");
    }

    @Test void lateOrdersAndStats() throws Exception {
        newPo(5, LocalDate.now().minusDays(3));
        JsonNode late = call("GET", "/api/production-orders/late", "MANAGER", "m", null, 200);
        assertThat(late.size()).isGreaterThanOrEqualTo(1);
        JsonNode stats = call("GET", "/api/production-orders/stats", "MANAGER", "m", null, 200);
        assertThat(stats.get("late").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(stats.get("byStatus").has("PLANNED")).isTrue();
    }

    @Test void pauseResumeCancel() throws Exception {
        UUID po = newPo(5, null);
        post("/api/production-orders/" + po + "/pause", "PRODUCTION_MANAGER", null, 409);
        post("/api/production-orders/" + po + "/cancel", "PRODUCTION_MANAGER", null, 200);
        post("/api/production-orders/" + po + "/release", "PRODUCTION_MANAGER", null, 409);
    }

    @Test void incidentsAndWorkstations() throws Exception {
        UUID po = newPo(5, null);
        call("POST", "/api/incidents?productionOrderId=" + po, "OPERATOR", "alice", Map.of("severity", "HIGH", "description", "Jam"), 201);
        mvc.perform(get("/api/incidents").param("productionOrderId", po.toString()).with(as("MANAGER", "m"))).andExpect(jsonPath("$.content[0].reportedBy").value("alice"));
        call("POST", "/api/workstations", "PRODUCTION_MANAGER", "pm", Map.of("code", "WS-DTF-1", "name", "Poste DTF 1", "machineCode", "M-DTF-01"), 201);
    }
}
