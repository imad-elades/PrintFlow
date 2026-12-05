package com.printflow.payment.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Access rules and signature checks of the payment API (no outbound calls needed). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentApiTest {
    @Autowired MockMvc mvc;
    @Autowired com.printflow.payment.domain.PaymentRepository repo;
    static RequestPostProcessor asUser(String role, String username) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", username));
    }
    static RequestPostProcessor as(String role) { return asUser(role, role.toLowerCase()); }
    final String id = UUID.randomUUID().toString();

    @Test void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/payments/config")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/payments")).andExpect(status().isUnauthorized());
    }

    @Test void configIsTestModeForAnyAuthenticatedUser() throws Exception {
        mvc.perform(get("/api/payments/config").with(as("CUSTOMER"))).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("test"));
    }

    @Test void customerCannotUseStaffActions() throws Exception {
        for (String a : new String[]{"collect", "validate-transfer", "reject-transfer", "refund"})
            mvc.perform(post("/api/payments/" + id + "/" + a).with(as("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/payments").with(as("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test void operatorCannotPayOrListOrRefund() throws Exception {
        mvc.perform(post("/api/payments/intents").with(as("OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"orderId\":\"" + id + "\",\"method\":\"COD\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/payments").with(as("OPERATOR"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/payments/" + id + "/refund").with(as("OPERATOR"))).andExpect(status().isForbidden());
    }

    @Test void staffActionOnUnknownPaymentIs404() throws Exception {
        mvc.perform(post("/api/payments/" + id + "/collect").with(as("SALES"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/payments/" + id + "/refund").with(as("MANAGER"))).andExpect(status().isNotFound());
    }

    @Test void testEmailIsAdminOnly() throws Exception {
        mvc.perform(post("/api/payments/test-email").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"a@b.co\"}")).andExpect(status().isForbidden());
    }

    @Test void webhooksNeedAValidSignature() throws Exception {
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content("{\"paymentId\":\"" + id + "\",\"event\":\"payment.succeeded\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/webhook").header("X-Signature", "deadbeef").contentType(MediaType.APPLICATION_JSON).content("{\"paymentId\":\"" + id + "\",\"event\":\"payment.succeeded\"}")).andExpect(status().isUnauthorized());
    }

    @Test void cmiCallbackWithoutStoreKeyIsRefused() throws Exception {
        mvc.perform(post("/api/payments/callback/cmi").contentType(MediaType.APPLICATION_FORM_URLENCODED).content("oid=" + id + "&amount=10.00&HASH=zz"))
            .andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(401), org.hamcrest.Matchers.is(503))));
    }

    @Test void actuatorHealthDoesNotFailWhenSmtpIsOffline() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test void customerCannotCreateIntentForAnotherCustomerOrder() throws Exception {
        UUID orderId = UUID.randomUUID();
        com.printflow.payment.domain.Payment p = new com.printflow.payment.domain.Payment();
        p.id = UUID.randomUUID();
        p.orderId = orderId;
        p.orderNumber = "PF-2026-IDOR";
        p.customerId = UUID.randomUUID();
        p.amount = new java.math.BigDecimal("100.00");
        p.currency = "MAD";
        p.status = com.printflow.payment.domain.Payment.Status.REQUIRES_PAYMENT;
        p.method = "TEST_CARD";
        p.provider = "simulator";
        p.providerRef = "pi_idor_test";
        p.createdBy = "customer_a";
        p.receiptEmail = "a@example.test";
        p.createdAt = p.updatedAt = java.time.Instant.now();
        repo.save(p);

        mvc.perform(post("/api/payments/intents").with(asUser("CUSTOMER", "customer_b"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"orderId\":\"" + orderId + "\"}"))
            .andExpect(status().isNotFound());
    }
}
