package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.printflow.PrintFlowModel.Customer;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
import com.printflow.odooconnector.printflow.PrintFlowException;
import com.printflow.odooconnector.printflow.PrintFlowProperties;
import com.printflow.odooconnector.printflow.PrintFlowReader;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceSyncTest {

    private static final UUID BROKEN_CUSTOMER = UUID.randomUUID();

    @Test
    void oneFailingOrderDoesNotStopTheOthers() {
        var ok1 = new OrderSummary(UUID.randomUUID(), "PF-1", UUID.randomUUID(), "DELIVERED", BigDecimal.TEN, Instant.now());
        var broken = new OrderSummary(UUID.randomUUID(), "PF-2", BROKEN_CUSTOMER, "DELIVERED", BigDecimal.TEN, Instant.now());
        var ok3 = new OrderSummary(UUID.randomUUID(), "PF-3", UUID.randomUUID(), "DELIVERED", BigDecimal.TEN, Instant.now());

        var props = new PrintFlowProperties(new PrintFlowProperties.Services("o", "c", "k", "i"),
                new PrintFlowProperties.Auth("bot-user", "t", null, null, "u", "p"));
        PrintFlowReader reader = new PrintFlowReader(props, () -> "tok", RestClient.builder()) {
            @Override public List<OrderSummary> deliveredOrders() { return List.of(ok1, broken, ok3); }
            @Override public OrderDetail order(UUID id) {
                var o = List.of(ok1, broken, ok3).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
                return new OrderDetail(o, List.of());
            }
            @Override public Customer customer(UUID id) {
                if (id.equals(BROKEN_CUSTOMER)) throw new PrintFlowException("PrintFlow refused GET /api/customers (HTTP 403)");
                return new Customer(id, "C", "BUSINESS", "Client", null, null, null);
            }
        };
        OdooInvoicer invoicer = new OdooInvoicer(new OdooInvoicerTest.FakeOdoo(), new InvoicingProperties(false, false)) {
            @Override public InvoiceResult invoice(OrderDetail d, Customer c) {
                return new InvoiceResult(d.order().orderNumber(), InvoiceResult.Status.CREATED, 1, "draft", null, null, null, List.of(), null);
            }
        };

        List<InvoiceResult> results = new InvoiceSync(reader, invoicer).syncDeliveredOrders();

        assertThat(results).extracting(InvoiceResult::orderNumber).containsExactly("PF-1", "PF-2", "PF-3");
        assertThat(results).extracting(InvoiceResult::status).containsExactly(
                InvoiceResult.Status.CREATED, InvoiceResult.Status.FAILED, InvoiceResult.Status.CREATED);
        assertThat(results.get(1).error()).contains("403");
    }
}
