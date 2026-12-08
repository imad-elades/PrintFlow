package com.printflow.odooconnector.printflow;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Read-only inventory access, against a fake inventory-service answering its real JSON shapes. */
class InventoryReaderTest {

    private static final String INVENTORY = "http://inventory.test";
    private static final UUID WHITE_INK = UUID.fromString("d7df1c32-0000-4000-8000-000000000001");

    private MockRestServiceServer printflow;
    private InventoryReader reader;

    @BeforeEach
    void setUp() {
        var props = new PrintFlowProperties(new PrintFlowProperties.Services("o", "c", "k", INVENTORY),
                new PrintFlowProperties.Auth("bot-user", "http://kc.test/token", null, "service-secret", "odoo-bot", "pw"));
        RestClient.Builder builder = RestClient.builder();
        printflow = MockRestServiceServer.bindTo(builder).build();
        reader = new InventoryReader(props, () -> "service-token", builder);
    }

    @Test
    void readsTheStockAlertsWithTheServiceToken() {
        printflow.expect(requestTo(INVENTORY + "/api/stock-alerts"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer service-token"))
                .andRespond(withSuccess("""
                        [{"materialId":"%s","sku":"INK-WHITE-1L","name":"Encre DTF Blanche 1L","unit":"L",
                          "onHand":6.0,"reserved":0.0,"available":6.0,"minThreshold":10.0,"low":true}]
                        """.formatted(WHITE_INK), MediaType.APPLICATION_JSON));

        var alerts = reader.stockAlerts();

        assertThat(alerts).singleElement().satisfies(a -> {
            assertThat(a.sku()).isEqualTo("INK-WHITE-1L");
            assertThat(a.available()).isEqualByComparingTo("6");
            assertThat(a.minThreshold()).isEqualByComparingTo("10");
            assertThat(a.unit()).isEqualTo("L");
        });
        printflow.verify();
    }

    @Test
    void lastReceiptIsTheNewestReceiptMovement() {
        printflow.expect(requestTo(org.hamcrest.Matchers.startsWith(INVENTORY + "/api/stock-movements?")))
                .andExpect(queryParam("materialId", WHITE_INK.toString()))
                .andExpect(queryParam("type", "RECEIPT"))
                .andExpect(queryParam("sort", "createdAt,desc"))
                .andExpect(queryParam("size", "1"))
                .andRespond(withSuccess("""
                        {"content":[{"id":"%s","materialId":"%s","type":"RECEIPT","quantity":10.0,"reason":"Achat",
                          "reference":"BL-12","createdBy":"warehouse","createdAt":"2026-12-07T20:23:37.899025Z","updatedAt":null}],
                         "page":{"size":1,"number":0,"totalElements":3,"totalPages":3}}
                        """.formatted(UUID.randomUUID(), WHITE_INK), MediaType.APPLICATION_JSON));

        assertThat(reader.lastReceipt(WHITE_INK)).isEqualTo(Instant.parse("2026-12-07T20:23:37.899025Z"));
    }

    @Test
    void aMaterialNeverRestockedHasNoLastReceipt() {
        printflow.expect(requestTo(org.hamcrest.Matchers.startsWith(INVENTORY + "/api/stock-movements?")))
                .andRespond(withSuccess("""
                        {"content":[],"page":{"size":1,"number":0,"totalElements":0,"totalPages":0}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(reader.lastReceipt(WHITE_INK)).isNull();
    }

    @Test
    void aRefusalPointsToTheAccessQuestion() {
        printflow.expect(requestTo(INVENTORY + "/api/stock-alerts")).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(reader::stockAlerts)
                .isInstanceOf(PrintFlowException.class)
                .hasMessageContaining("HTTP 403")
                .hasMessageContaining("CADRAGE.md §7 Q3");
    }

    @Test
    void theServiceAccountIsDerivedFromTheSameKeycloakSettings() {
        var bot = new PrintFlowProperties.Auth("bot-user", "http://kc.test/token", null, "service-secret", "odoo-bot", "pw");

        var service = bot.asServiceAccount();

        assertThat(service.serviceAccount()).isTrue();
        assertThat(service.effectiveClientId()).isEqualTo("printflow-services");
        assertThat(service.tokenUri()).isEqualTo("http://kc.test/token");
        assertThat(service.clientSecret()).isEqualTo("service-secret");
        assertThat(service.password()).as("the bot password is not carried over").isNull();
    }
}
