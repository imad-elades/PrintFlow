package com.printflow.odooconnector.payment;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooProperties;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceStatusReaderTest {

    /** Fake Odoo answering account.move.search_read like Odoo 17 (oldest first, empty fields = false). */
    static class FakeOdoo extends OdooClient {
        final List<Map<String, Object>> moves = new ArrayList<>();
        final List<List<?>> searchedChunks = new ArrayList<>();

        FakeOdoo() { super(new OdooProperties(false, "http://fake-odoo", "db", "user", "pw"), RestClient.builder()); }

        void move(int id, String origin, Object name, String state, String paymentState, double total, double residual, Object due) {
            Map<String, Object> m = new HashMap<>(Map.of("id", id, "invoice_origin", origin, "name", name, "state", state,
                    "payment_state", paymentState, "amount_total", total, "amount_residual", residual, "invoice_date_due", due));
            moves.add(m);
        }

        @Override
        public Object executeKw(String model, String method, List<?> args, Map<String, ?> kwargs) {
            assertThat(model + "." + method).isEqualTo("account.move.search_read");
            List<?> domain = (List<?>) args.get(0);
            List<?> chunk = (List<?>) ((List<?>) domain.get(1)).get(2);
            searchedChunks.add(chunk);
            return moves.stream().filter(m -> chunk.contains(m.get("invoice_origin"))).toList();
        }
    }

    @Test
    void readsTheStatusOfEachInvoicedOrder() {
        var odoo = new FakeOdoo();
        odoo.move(6, "PF-1", "FAC/2026/00001", "posted", "partial", 4104.0, 2104.0, "2026-12-31");
        odoo.move(7, "PF-2", "/", "draft", "not_paid", 6840.0, 6840.0, false);
        odoo.move(8, "PF-4", "INV/2026/00001", "draft", "not_paid", 10.0, 10.0, false);   // number proposed, not legal

        Map<String, InvoiceStatus> found = new InvoiceStatusReader(odoo).forOrders(List.of("PF-1", "PF-2", "PF-3", "PF-4"));

        assertThat(found).containsOnlyKeys("PF-1", "PF-2", "PF-4");
        assertThat(found.get("PF-4").invoiceNumber()).as("a proposed number of a draft is not shown").isNull();
        assertThat(found.get("PF-1")).isEqualTo(new InvoiceStatus("PF-1", 6, "FAC/2026/00001", PaymentStatus.PARTIAL,
                "posted", "partial", new BigDecimal("4104.00"), new BigDecimal("2104.00"), LocalDate.of(2026, 12, 31)));
        assertThat(found.get("PF-2").invoiceNumber()).as("a draft has no legal number yet").isNull();
        assertThat(found.get("PF-2").status()).isEqualTo(PaymentStatus.DRAFT);
        assertThat(found.get("PF-2").dueDate()).isNull();
    }

    @Test
    void aCancelledInvoiceNeverHidesTheLiveOneOfTheSameOrder() {
        var odoo = new FakeOdoo();
        odoo.move(6, "PF-1", "FAC/2026/00001", "cancel", "not_paid", 4104.0, 4104.0, false);
        odoo.move(9, "PF-1", "FAC/2026/00004", "posted", "paid", 4104.0, 0.0, false);
        odoo.move(10, "PF-2", "FAC/2026/00005", "posted", "not_paid", 100.0, 100.0, false);
        odoo.move(11, "PF-2", "/", "cancel", "not_paid", 100.0, 100.0, false);

        Map<String, InvoiceStatus> found = new InvoiceStatusReader(odoo).forOrders(List.of("PF-1", "PF-2"));

        assertThat(found.get("PF-1").invoiceId()).isEqualTo(9);
        assertThat(found.get("PF-2").invoiceId()).isEqualTo(10);
    }

    @Test
    void asksOdooOncePerChunkOf200Orders() {
        var odoo = new FakeOdoo();
        List<String> orders = IntStream.range(0, 450).mapToObj(i -> "PF-" + i).toList();

        new InvoiceStatusReader(odoo).forOrders(orders);

        assertThat(odoo.searchedChunks).extracting(List::size).containsExactly(200, 200, 50);
    }

    @Test
    void summaryCountsEveryStatusAndOnlyOwedMoney() {
        var snapshot = new PaymentSnapshot(Instant.parse("2026-12-07T23:00:00Z"), List.of(
                new InvoiceStatus("PF-1", 6, "FAC/1", PaymentStatus.PARTIAL, "posted", "partial", new BigDecimal("4104.00"), new BigDecimal("2104.00"), null),
                new InvoiceStatus("PF-2", 7, null, PaymentStatus.DRAFT, "draft", "not_paid", new BigDecimal("6840.00"), new BigDecimal("6840.00"), null),
                new InvoiceStatus("PF-3", 8, "FAC/2", PaymentStatus.UNPAID, "posted", "not_paid", new BigDecimal("120.00"), new BigDecimal("120.00"), null),
                new InvoiceStatus("PF-4", 9, "FAC/3", PaymentStatus.PAID, "posted", "paid", new BigDecimal("50.00"), new BigDecimal("0.00"), null)));

        PaymentSnapshot.Summary s = snapshot.summary();

        assertThat(s.invoices()).isEqualTo(4);
        assertThat(s.byStatus()).containsKeys(PaymentStatus.values())
                .containsEntry(PaymentStatus.PARTIAL, 1).containsEntry(PaymentStatus.DRAFT, 1)
                .containsEntry(PaymentStatus.UNPAID, 1).containsEntry(PaymentStatus.PAID, 1).containsEntry(PaymentStatus.CANCELLED, 0);
        assertThat(s.outstandingAmount()).as("drafts are not owed yet").isEqualByComparingTo("2224.00");
    }
}
