package com.printflow.order.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.order.remote.RemoteServices;
import com.printflow.order.remote.RemoteServices.*;
import java.math.BigDecimal;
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
class OrderFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean RemoteServices remote;

    final UUID customerId = UUID.randomUUID(), productId = UUID.randomUUID(), variantId = UUID.randomUUID();
    final UUID approved = UUID.randomUUID(), pending = UUID.randomUUID();

    static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", role.toLowerCase()));
    }

    @BeforeEach void stubs() {
        when(remote.customer(customerId)).thenReturn(new CustomerView(customerId, "Atlas", true));
        when(remote.currentCustomer()).thenReturn(new CustomerView(customerId, "Atlas", true));
        when(remote.variant(variantId)).thenReturn(new VariantView(variantId, productId, "TS-M-BLK", new BigDecimal("2.00"), true));
        when(remote.product(productId)).thenReturn(new ProductView(productId, "T-shirt", new BigDecimal("40.00"), true));
        when(remote.artworkVersion(approved)).thenReturn(new ArtworkVersionView(approved, "APPROVED"));
        when(remote.artworkVersion(pending)).thenReturn(new ArtworkVersionView(pending, "PENDING"));
        when(remote.createProductionOrder(any())).thenReturn(new ProductionOrderView(UUID.randomUUID(), "PLANNED"));
    }

    JsonNode call(String url, String role, Object body, int expected) throws Exception {
        var b = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(as(role));
        if (body != null) b = b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        String res = mvc.perform(b).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }

    Map<String, Object> item(int qty, UUID artwork) {
        return artwork == null ? Map.of("productVariantId", variantId, "quantity", qty)
            : Map.of("productVariantId", variantId, "quantity", qty, "artworkVersionId", artwork);
    }

    String newOrder(int qty, UUID artwork) throws Exception {
        return call("/api/orders", "SALES", Map.of("customerId", customerId, "items", List.of(item(qty, artwork))), 201).get("order").get("id").asText();
    }

    @Test void unauthenticatedAndWrongRole() throws Exception {
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/orders").with(as("WAREHOUSE"))).andExpect(status().isForbidden());
        call("/api/orders", "OPERATOR", Map.of("customerId", customerId, "items", List.of(item(1, null))), 403);
    }

    @Test void priceUsesVolumeDiscount() throws Exception {
        // 42.00 per piece, 100 pieces => 10% off => 37.80 * 100 = 3780.00
        JsonNode o = call("/api/orders", "SALES", Map.of("customerId", customerId, "items", List.of(item(100, approved))), 201);
        org.assertj.core.api.Assertions.assertThat(o.get("order").get("totalAmount").decimalValue()).isEqualByComparingTo("3780.00");
        org.assertj.core.api.Assertions.assertThat(o.get("items").get(0).get("unitPrice").decimalValue()).isEqualByComparingTo("37.80");
    }

    @Test void confirmRequiresApprovedArtwork_RG02() throws Exception {
        String noArt = newOrder(10, null);
        call("/api/orders/" + noArt + "/confirm", "SALES", null, 409);
        String pend = newOrder(10, pending);
        call("/api/orders/" + pend + "/confirm", "SALES", null, 409);
    }

    @Test void fullLifecycleWithHistoryAndRoleChecks() throws Exception {
        String id = newOrder(20, approved);
        JsonNode confirmed = call("/api/orders/" + id + "/confirm", "SALES", null, 200);
        org.assertj.core.api.Assertions.assertThat(confirmed.get("order").get("status").asText()).isEqualTo("CONFIRMED");
        org.assertj.core.api.Assertions.assertThat(confirmed.get("productionLinked").asBoolean()).isTrue();
        call("/api/orders/" + id + "/confirm", "SALES", null, 409);   // not DRAFT anymore

        call("/api/orders/" + id + "/transition", "SALES", Map.of("toStatus", "IN_PRODUCTION"), 403);
        call("/api/orders/" + id + "/transition", "OPERATOR", Map.of("toStatus", "READY"), 409);       // illegal jump
        call("/api/orders/" + id + "/transition", "PRODUCTION_MANAGER", Map.of("toStatus", "IN_PRODUCTION"), 200);
        call("/api/orders/" + id + "/transition", "PRODUCTION_MANAGER", Map.of("toStatus", "QUALITY_CHECK"), 200);
        call("/api/orders/" + id + "/transition", "PRODUCTION_MANAGER", Map.of("toStatus", "READY"), 403);   // RG08: only quality releases
        call("/api/orders/" + id + "/transition", "QUALITY", Map.of("toStatus", "READY"), 200);
        call("/api/orders/" + id + "/transition", "SALES", Map.of("toStatus", "SHIPPED"), 200);
        JsonNode done = call("/api/orders/" + id + "/transition", "SALES", Map.of("toStatus", "DELIVERED"), 200);
        org.assertj.core.api.Assertions.assertThat(done.get("history").size()).isEqualTo(7);   // RG11
        org.assertj.core.api.Assertions.assertThat(done.get("history").get(1).get("changedBy").asText()).isEqualTo("sales");
        call("/api/orders/" + id + "/transition", "ADMIN", Map.of("toStatus", "CANCELLED"), 409);
    }

    @Test void reworkLoopAfterFailedQuality() throws Exception {
        String id = newOrder(5, approved);
        call("/api/orders/" + id + "/confirm", "SALES", null, 200);
        call("/api/orders/" + id + "/transition", "PRODUCTION_MANAGER", Map.of("toStatus", "IN_PRODUCTION"), 200);
        call("/api/orders/" + id + "/transition", "PRODUCTION_MANAGER", Map.of("toStatus", "QUALITY_CHECK"), 200);
        call("/api/orders/" + id + "/transition", "QUALITY", Map.of("toStatus", "IN_PRODUCTION", "comment", "rework"), 200);
    }

    @Test void productionFailureKeepsConfirmationAndCanBeRetried() throws Exception {
        String id = newOrder(5, approved);
        when(remote.createProductionOrder(any())).thenThrow(new com.printflow.order.web.error.RemoteServiceException("down", null));
        JsonNode c = call("/api/orders/" + id + "/confirm", "SALES", null, 200);
        org.assertj.core.api.Assertions.assertThat(c.get("order").get("status").asText()).isEqualTo("CONFIRMED");
        org.assertj.core.api.Assertions.assertThat(c.get("productionLinked").asBoolean()).isFalse();
        reset(remote);
        stubs();
        JsonNode r = call("/api/orders/" + id + "/retry-production", "SALES", null, 200);
        org.assertj.core.api.Assertions.assertThat(r.get("productionLinked").asBoolean()).isTrue();
    }

    @Test void quoteToOrderFlow() throws Exception {
        JsonNode q = call("/api/quotes", "SALES", Map.of("customerId", customerId, "lines", List.of(item(10, approved))), 201);
        String qid = q.get("quote").get("id").asText();
        call("/api/quotes/" + qid + "/accept", "SALES", null, 409);                 // still DRAFT
        call("/api/quotes/" + qid + "/send", "SALES", null, 200);
        JsonNode order = call("/api/quotes/" + qid + "/accept", "SALES", null, 200);
        org.assertj.core.api.Assertions.assertThat(order.get("order").get("status").asText()).isEqualTo("DRAFT");
        org.assertj.core.api.Assertions.assertThat(order.get("order").get("quoteId").asText()).isEqualTo(qid);
        org.assertj.core.api.Assertions.assertThat(order.get("items").size()).isEqualTo(1);
        mvc.perform(get("/api/quotes/" + qid).with(as("SALES"))).andExpect(jsonPath("$.quote.status").value("ACCEPTED"));
    }

    @Test void expiredQuoteCannotBeAccepted() throws Exception {
        JsonNode q = call("/api/quotes", "SALES", Map.of("customerId", customerId, "validUntil", "2020-01-01", "lines", List.of(item(10, null))), 201);
        String qid = q.get("quote").get("id").asText();
        call("/api/quotes/" + qid + "/send", "SALES", null, 200);
        call("/api/quotes/" + qid + "/accept", "SALES", null, 409);
    }

    @Test void validationAndUnknown() throws Exception {
        call("/api/orders", "SALES", Map.of("customerId", customerId, "items", List.of()), 400);
        call("/api/orders", "SALES", Map.of("customerId", customerId, "items", List.of(item(-3, null))), 400);
        mvc.perform(get("/api/orders/" + UUID.randomUUID()).with(as("SALES"))).andExpect(status().isNotFound());
        String id = newOrder(1, approved);
        call("/api/orders/" + id + "/transition", "ADMIN", Map.of("toStatus", "NOPE"), 400);
    }

    @Test void customerPortalSeesOnlyOwnOrders() throws Exception {
        String id = newOrder(3, approved);
        mvc.perform(get("/api/orders/mine").with(as("CUSTOMER"))).andExpect(status().isOk()).andExpect(jsonPath("$.page.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
        mvc.perform(get("/api/orders/" + id).with(as("CUSTOMER"))).andExpect(status().isOk());
        when(remote.currentCustomer()).thenReturn(new CustomerView(UUID.randomUUID(), "Other", true));
        mvc.perform(get("/api/orders/" + id).with(as("CUSTOMER"))).andExpect(status().isForbidden());
        call("/api/orders/" + id + "/transition", "CUSTOMER", Map.of("toStatus", "CANCELLED"), 403);
        call("/api/orders/" + id + "/transition", "CUSTOMER", null, 403);
    }

    @Test void statsCountByStatus() throws Exception {
        newOrder(1, approved);
        mvc.perform(get("/api/orders/stats").with(as("MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.DRAFT").isNumber()).andExpect(jsonPath("$.DELIVERED").isNumber());
    }
}
