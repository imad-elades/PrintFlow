package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.payment.InvoiceStatus;
import com.printflow.odooconnector.payment.InvoiceStatusReader;
import com.printflow.odooconnector.payment.PaymentStatus;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceSyncTest {

    private static final UUID BROKEN_CUSTOMER = UUID.randomUUID();
    private static final PrintFlowProperties PROPS = new PrintFlowProperties(new PrintFlowProperties.Services("o", "c", "k", "i"),
            new PrintFlowProperties.Auth("bot-user", "t", null, null, "u", "p"));

    private static OrderSummary order(String number, UUID customer) {
        return new OrderSummary(UUID.randomUUID(), number, customer, "DELIVERED", BigDecimal.TEN, Instant.now());
    }

    /** Fake PrintFlow serving the given delivered orders and remembering which details were read. */
    static class FakePrintFlow extends PrintFlowReader {
        final List<OrderSummary> delivered;
        final List<String> detailsRead = new ArrayList<>();

        FakePrintFlow(List<OrderSummary> delivered) {
            super(PROPS, () -> "tok", RestClient.builder());
            this.delivered = delivered;
        }

        @Override public List<OrderSummary> deliveredOrders() { return delivered; }

        @Override public OrderDetail order(UUID id) {
            var o = delivered.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            detailsRead.add(o.orderNumber());
            return new OrderDetail(o, List.of());
        }

        @Override public Customer customer(UUID id) {
            if (id.equals(BROKEN_CUSTOMER)) throw new PrintFlowException("PrintFlow refused GET /api/customers (HTTP 403)");
            return new Customer(id, "C", "BUSINESS", "Client", null, null, null, null);
        }
    }

    /** Fake invoicer: every order it is asked about gets a draft invoice. */
    static OdooInvoicer invoicer() {
        return new OdooInvoicer(new OdooInvoicerTest.FakeOdoo(), new InvoicingProperties(false, false, 30)) {
            @Override public InvoiceResult invoice(OrderDetail d, Customer c) {
                return new InvoiceResult(d.order().orderNumber(), InvoiceResult.Status.CREATED, 1, "draft", null, null, null, List.of(), null);
            }
        };
    }

    static InvoiceStatus draft(String orderNumber) {
        return new InvoiceStatus(orderNumber, 1, null, PaymentStatus.DRAFT, "draft", "not_paid", BigDecimal.TEN, BigDecimal.TEN, null);
    }

    /** Fake Odoo read: answers each call with the next scripted set of invoiced orders (or failure). */
    static class FakeInvoices extends InvoiceStatusReader {
        final Deque<Object> answers = new ArrayDeque<>();
        int calls;

        FakeInvoices(Object... answers) { super(null); this.answers.addAll(List.of(answers)); }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, InvoiceStatus> forOrders(List<String> orderNumbers) {
            calls++;
            Object next = answers.size() > 1 ? answers.poll() : answers.peek();
            if (next instanceof RuntimeException e) throw e;
            return ((Set<String>) next).stream().map(InvoiceSyncTest::draft)
                    .collect(Collectors.toMap(InvoiceStatus::orderNumber, Function.identity()));
        }
    }

    @Test
    void oneFailingOrderDoesNotStopTheOthers() {
        var printflow = new FakePrintFlow(List.of(order("PF-1", UUID.randomUUID()), order("PF-2", BROKEN_CUSTOMER), order("PF-3", UUID.randomUUID())));

        List<InvoiceResult> results = new InvoiceSync(printflow, invoicer(), new FakeInvoices(Set.of())).syncDeliveredOrders().results();

        assertThat(results).extracting(InvoiceResult::orderNumber).containsExactly("PF-1", "PF-2", "PF-3");
        assertThat(results).extracting(InvoiceResult::status).containsExactly(
                InvoiceResult.Status.CREATED, InvoiceResult.Status.FAILED, InvoiceResult.Status.CREATED);
        assertThat(results.get(1).error()).contains("403");
    }

    @Test
    void ordersAlreadyInvoicedAreSkippedWithoutReadingTheirDetails() {
        var printflow = new FakePrintFlow(List.of(order("PF-OLD-1", UUID.randomUUID()), order("PF-NEW", UUID.randomUUID()),
                order("PF-OLD-2", UUID.randomUUID())));

        List<InvoiceResult> results = new InvoiceSync(printflow, invoicer(), new FakeInvoices(Set.of("PF-OLD-1", "PF-OLD-2")))
                .syncDeliveredOrders().results();

        assertThat(printflow.detailsRead).containsExactly("PF-NEW");
        assertThat(results).extracting(InvoiceResult::status).containsExactly(
                InvoiceResult.Status.ALREADY_INVOICED, InvoiceResult.Status.CREATED, InvoiceResult.Status.ALREADY_INVOICED);
    }

    @Test
    void invoicesCreatedDuringTheRunAppearInThePaymentViewAtOnce() {
        var printflow = new FakePrintFlow(List.of(order("PF-B", UUID.randomUUID()), order("PF-A", UUID.randomUUID())));
        var odoo = new FakeInvoices(Set.of("PF-B"), Set.of("PF-A", "PF-B"));

        InvoiceSync.Outcome outcome = new InvoiceSync(printflow, invoicer(), odoo).syncDeliveredOrders();

        assertThat(odoo.calls).isEqualTo(2);
        assertThat(outcome.invoices()).extracting(InvoiceStatus::orderNumber).containsExactly("PF-A", "PF-B");
    }

    @Test
    void nothingCreatedMeansOdooIsReadOnlyOnce() {
        var printflow = new FakePrintFlow(List.of(order("PF-A", UUID.randomUUID())));
        var odoo = new FakeInvoices(Set.of("PF-A"));

        new InvoiceSync(printflow, invoicer(), odoo).syncDeliveredOrders();

        assertThat(odoo.calls).isEqualTo(1);
    }

    @Test
    void aFailedRereadKeepsTheRunAndTheFirstView() {
        var printflow = new FakePrintFlow(List.of(order("PF-OLD", UUID.randomUUID()), order("PF-NEW", UUID.randomUUID())));
        var odoo = new FakeInvoices(Set.of("PF-OLD"), new OdooException("Odoo unreachable"));

        InvoiceSync.Outcome outcome = new InvoiceSync(printflow, invoicer(), odoo).syncDeliveredOrders();

        assertThat(outcome.results()).extracting(InvoiceResult::status)
                .containsExactly(InvoiceResult.Status.ALREADY_INVOICED, InvoiceResult.Status.CREATED);
        assertThat(outcome.invoices()).extracting(InvoiceStatus::orderNumber).containsExactly("PF-OLD");
    }
}
