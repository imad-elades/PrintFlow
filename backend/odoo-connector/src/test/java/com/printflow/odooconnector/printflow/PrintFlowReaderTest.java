package com.printflow.odooconnector.printflow;

import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Read-only PrintFlow access, against fake services answering the real JSON shapes of order- and customer-service. */
class PrintFlowReaderTest {

    private static final String ORDER = "http://order.test";
    private static final String CUSTOMER = "http://customer.test";
    private static final UUID ORDER_ID = UUID.fromString("ae637b0b-a8cb-47d0-9de9-c438cc1db749");
    private static final UUID CUSTOMER_ID = UUID.fromString("9a52f76f-7d1d-433b-9029-c9dfaad9b750");

    private MockRestServiceServer printflow;
    private PrintFlowReader reader;

    @BeforeEach
    void setUp() {
        var props = new PrintFlowProperties(
                new PrintFlowProperties.Services(ORDER, CUSTOMER, "http://catalog.test", "http://inventory.test"),
                new PrintFlowProperties.Auth("bot-user", "http://kc.test/token", null, null, "odoo-bot", "pw"));
        RestClient.Builder builder = RestClient.builder();
        printflow = MockRestServiceServer.bindTo(builder).build();
        reader = new PrintFlowReader(props, () -> "test-token", builder);
    }

    private static String order(String number) {
        return """
            {"id":"%s","orderNumber":"%s","customerId":"%s","status":"DELIVERED","totalAmount":3420.0,
             "requiredDate":"2026-12-12","productionOrderId":null,"notes":"x",
             "createdAt":"2026-12-07T20:23:42.561730Z","updatedAt":"2026-12-07T20:23:45.401947Z"}
            """.formatted(UUID.randomUUID(), number, CUSTOMER_ID);
    }

    @Test
    void deliveredOrdersReadsEveryPageWithTheBearerToken() {
        printflow.expect(requestTo(org.hamcrest.Matchers.startsWith(ORDER + "/api/orders?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("status", "DELIVERED"))
                .andExpect(queryParam("page", "0"))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("{\"content\":[" + order("PF-1") + "," + order("PF-2")
                        + "],\"page\":{\"size\":50,\"number\":0,\"totalElements\":3,\"totalPages\":2}}", MediaType.APPLICATION_JSON));
        printflow.expect(requestTo(org.hamcrest.Matchers.startsWith(ORDER + "/api/orders?")))
                .andExpect(queryParam("page", "1"))
                .andRespond(withSuccess("{\"content\":[" + order("PF-3")
                        + "],\"page\":{\"size\":50,\"number\":1,\"totalElements\":3,\"totalPages\":2}}", MediaType.APPLICATION_JSON));

        List<OrderSummary> orders = reader.deliveredOrders();

        assertThat(orders).extracting(OrderSummary::orderNumber).containsExactly("PF-1", "PF-2", "PF-3");
        assertThat(orders.get(0).totalAmount()).isEqualByComparingTo("3420");
        printflow.verify();
    }

    @Test
    void orderDetailGivesTheInvoiceLines() {
        printflow.expect(requestTo(ORDER + "/api/orders/" + ORDER_ID))
                .andRespond(withSuccess("""
                    {"order": %s,
                     "items":[{"id":"34420e8f-5f18-47ad-9532-1e9ba96cb586","orderId":"%s",
                               "productVariantId":"541c461b-32e8-4ec4-95d3-001c1c8afe99",
                               "description":"T-shirt coton 180g / TS-180-M-BLA","quantity":80,"unitPrice":42.75,
                               "customizationNotes":"Impression DTF atelier"}],
                     "history":[], "productionLinked":true}
                    """.formatted(order("PF-2026-36BAE7F7"), ORDER_ID), MediaType.APPLICATION_JSON));

        OrderDetail detail = reader.order(ORDER_ID);

        assertThat(detail.order().orderNumber()).isEqualTo("PF-2026-36BAE7F7");
        assertThat(detail.items()).singleElement().satisfies(line -> {
            assertThat(line.description()).isEqualTo("T-shirt coton 180g / TS-180-M-BLA");
            assertThat(line.quantity()).isEqualTo(80);
            assertThat(line.unitPrice()).isEqualByComparingTo(new BigDecimal("42.75"));
        });
    }

    @Test
    void customerGivesNameIceAndBillingAddress() {
        printflow.expect(requestTo(CUSTOMER + "/api/customers/" + CUSTOMER_ID))
                .andRespond(withSuccess("""
                    {"id":"%s","customerCode":"C-ATLAS","type":"BUSINESS","displayName":"Atlas Trail & Outdoor SARL",
                     "email":"achats@atlastrail.ma","phone":"+212 524 30 40 50","ice":"002987654000012","active":true}
                    """.formatted(CUSTOMER_ID), MediaType.APPLICATION_JSON));
        // Measured shape (customer-service AddressDto); the delivery address comes first, the billing one is flagged.
        printflow.expect(requestTo(CUSTOMER + "/api/addresses?customerId=" + CUSTOMER_ID + "&size=50"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                    {"content":[
                      {"id":"a1","customerId":"%1$s","label":"Base Ourika","street":"Km 18 Route de l'Ourika","city":"Marrakech",
                       "postalCode":"40200","country":"Maroc","billing":false},
                      {"id":"a2","customerId":"%1$s","label":"Boutique Guéliz","street":"19 Av. Mohammed VI","city":"Marrakech",
                       "postalCode":"40000","country":"Maroc","billing":true}],
                     "page":{"size":50,"number":0,"totalElements":2,"totalPages":1}}
                    """.formatted(CUSTOMER_ID), MediaType.APPLICATION_JSON));

        var customer = reader.customer(CUSTOMER_ID);

        assertThat(customer.customerCode()).isEqualTo("C-ATLAS");
        assertThat(customer.ice()).isEqualTo("002987654000012");
        assertThat(customer.billingAddress().street()).isEqualTo("19 Av. Mohammed VI");
        assertThat(customer.billingAddress().postalCode()).isEqualTo("40000");
        printflow.verify();
    }

    @Test
    void aRefusedReadExplainsWhatToDo() {
        printflow.expect(requestTo(CUSTOMER + "/api/customers/" + CUSTOMER_ID))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> reader.customer(CUSTOMER_ID))
                .isInstanceOf(PrintFlowException.class)
                .hasMessageContaining("HTTP 403")
                .hasMessageContaining("PRINTFLOW_AUTH_MODE");
    }
}
