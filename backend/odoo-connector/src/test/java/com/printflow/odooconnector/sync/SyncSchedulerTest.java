package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.invoicing.InvoiceResult;
import com.printflow.odooconnector.invoicing.InvoiceSync;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.payment.InvoiceStatus;
import com.printflow.odooconnector.payment.PaymentStatus;
import com.printflow.odooconnector.printflow.PrintFlowException;
import com.printflow.odooconnector.purchasing.PurchasingProperties;
import com.printflow.odooconnector.purchasing.Replenishment;
import com.printflow.odooconnector.purchasing.ReplenishmentResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class SyncSchedulerTest {

    private static final OdooProperties ON = new OdooProperties(true, "http://odoo", "db", "user", "pw");
    private static final OdooProperties OFF = new OdooProperties(false, null, null, null, null);
    private static final PurchasingProperties PURCHASING_ON = new PurchasingProperties(true, null);
    private static final PurchasingProperties PURCHASING_OFF = new PurchasingProperties(false, null);

    private static Replenishment purchases(Supplier<List<ReplenishmentResult>> run) {
        return new Replenishment(null, null, PURCHASING_ON) {
            @Override public List<ReplenishmentResult> run() { return run.get(); }
        };
    }

    private static final Replenishment NO_ALERT = purchases(List::of);

    private static SyncScheduler scheduler(OdooProperties odoo, InvoiceSync invoices) {
        return new SyncScheduler(odoo, invoices, PURCHASING_OFF, NO_ALERT);
    }

    private static InvoiceSync sync(Supplier<List<InvoiceResult>> run) {
        return new InvoiceSync(null, null, null) {
            @Override public Outcome syncDeliveredOrders() {
                return new Outcome(run.get(), List.of(new InvoiceStatus("PF-1", 1, null, PaymentStatus.DRAFT, "draft", "not_paid",
                        BigDecimal.TEN, BigDecimal.TEN, null)));
            }
        };
    }

    private static InvoiceResult result(String number, InvoiceResult.Status status, List<String> warnings) {
        return new InvoiceResult(number, status, 1, "draft", null, null, null, warnings, status == InvoiceResult.Status.FAILED ? "boom" : null);
    }

    @Test
    void disabledConnectorDoesNothingAtAll() {
        var scheduler = scheduler(OFF, sync(() -> { throw new AssertionError("must not sync when disabled"); }));

        scheduler.tick();

        assertThat(scheduler.lastReport()).isNull();
        assertThat(scheduler.payments()).isNull();
    }

    @Test
    void aRunIsCountedAndOnlyNoteworthyOrdersAreListed() {
        var scheduler = scheduler(ON, sync(() -> List.of(
                result("PF-1", InvoiceResult.Status.CREATED, List.of()),
                result("PF-2", InvoiceResult.Status.ALREADY_INVOICED, List.of()),
                result("PF-3", InvoiceResult.Status.FAILED, List.of()),
                result("PF-4", InvoiceResult.Status.ALREADY_INVOICED, List.of()))));

        scheduler.tick();

        SyncReport r = scheduler.lastReport();
        assertThat(r.delivered()).isEqualTo(4);
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.alreadyInvoiced()).isEqualTo(2);
        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.details()).extracting(InvoiceResult::orderNumber).containsExactly("PF-1", "PF-3");
        assertThat(r.runError()).isNull();
        assertThat(scheduler.createdSinceStart()).isEqualTo(1);
        assertThat(scheduler.payments().invoices()).extracting(InvoiceStatus::orderNumber).containsExactly("PF-1");
    }

    @Test
    void purchasingRunsEvenWhenInvoicingFailsAndIsReported() {
        var scheduler = new SyncScheduler(ON, sync(() -> { throw new PrintFlowException("order-service down"); }), PURCHASING_ON,
                purchases(() -> List.of(
                        new ReplenishmentResult("INK-WHITE-1L", ReplenishmentResult.Status.RFQ_CREATED, BigDecimal.TEN, "L", "Encres", "P00001", 21, List.of(), null),
                        new ReplenishmentResult("INK-MAGENTA-1L", ReplenishmentResult.Status.RFQ_CREATED, BigDecimal.TEN, "L", "Encres", "P00001", 21, List.of(), null),
                        new ReplenishmentResult("FILM-DTF-ROLL", ReplenishmentResult.Status.NO_SUPPLIER, null, null, null, null, null, List.of(), "add a vendor"))));

        scheduler.tick();

        assertThat(scheduler.lastReport().runError()).contains("order-service down");
        var p = scheduler.lastPurchases();
        assertThat(p.runError()).isNull();
        assertThat(p.rfqCreated()).isEqualTo(1);
        assertThat(p.linesCreated()).isEqualTo(2);
        assertThat(p.noSupplier()).isEqualTo(1);
        assertThat(scheduler.rfqCreatedSinceStart()).isEqualTo(1);
    }

    @Test
    void aPurchasingFailureIsRecordedAndNeverStopsInvoicing() {
        var scheduler = new SyncScheduler(ON, sync(List::of), PURCHASING_ON,
                purchases(() -> { throw new PrintFlowException("PrintFlow refused GET /api/stock-alerts (HTTP 403)"); }));

        scheduler.tick();

        assertThat(scheduler.lastReport().runError()).isNull();
        assertThat(scheduler.lastPurchases().runError()).contains("403");
    }

    @Test
    void theReportedDurationCoversTheWholeRun() {
        var scheduler = new SyncScheduler(ON, sync(List::of), PURCHASING_ON, purchases(() -> {
            try { Thread.sleep(40); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return List.of();
        }));

        scheduler.tick();

        assertThat(scheduler.lastPurchases().durationMs()).isGreaterThanOrEqualTo(40);
    }

    @Test
    void purchasingOffMeansNoPurchasingRun() {
        var scheduler = new SyncScheduler(ON, sync(List::of), PURCHASING_OFF,
                purchases(() -> { throw new AssertionError("must not run when ODOO_PURCHASE_ENABLED=false"); }));

        scheduler.tick();

        assertThat(scheduler.lastPurchases()).isNull();
        assertThat(scheduler.purchasingActive()).isFalse();
    }

    @Test
    void aFailedRunKeepsTheLastPaymentViewWithItsDate() {
        var runs = new AtomicInteger();
        var scheduler = scheduler(ON, sync(() -> {
            if (runs.incrementAndGet() > 1) throw new PrintFlowException("PrintFlow unreachable");
            return List.of();
        }));

        scheduler.tick();
        var firstView = scheduler.payments();
        scheduler.tick();

        assertThat(scheduler.lastReport().runError()).contains("unreachable");
        assertThat(scheduler.payments()).isSameAs(firstView);
    }

    @Test
    void everyFinishedRunIsHandedToTheSupervisionEvenAFailedOne() {
        var seen = new java.util.ArrayList<String>();
        SyncListener listener = new SyncListener() {
            @Override public void invoicesRun(SyncReport report, com.printflow.odooconnector.payment.PaymentSnapshot payments) {
                seen.add("F1 " + (report.runError() == null ? "ok" : report.runError()) + (payments == null ? " no-view" : " view"));
            }
            @Override public void purchasesRun(com.printflow.odooconnector.purchasing.PurchaseReport report) {
                seen.add("F3 " + (report.runError() == null ? "ok" : report.runError()));
            }
        };
        var scheduler = new SyncScheduler(ON, sync(() -> { throw new PrintFlowException("PrintFlow unreachable"); }), PURCHASING_ON,
                NO_ALERT, listener);

        scheduler.tick();

        assertThat(seen).containsExactly("F1 PrintFlow unreachable no-view", "F3 ok");
    }

    @Test
    void aBrokenSupervisionNeverStopsTheSync() {
        SyncListener broken = new SyncListener() {
            @Override public void invoicesRun(SyncReport r, com.printflow.odooconnector.payment.PaymentSnapshot p) { throw new IllegalStateException("bug"); }
            @Override public void purchasesRun(com.printflow.odooconnector.purchasing.PurchaseReport r) { throw new IllegalStateException("bug"); }
        };
        var scheduler = new SyncScheduler(ON, sync(List::of), PURCHASING_ON, NO_ALERT, broken);

        scheduler.tick();   // must not throw

        assertThat(scheduler.lastReport().runError()).isNull();
        assertThat(scheduler.lastPurchases().runError()).isNull();
    }

    @Test
    void eachFlowHasItsOwnTick() {
        var invoiceRuns = new AtomicInteger();
        var purchaseRuns = new AtomicInteger();
        var scheduler = new SyncScheduler(ON, sync(() -> { invoiceRuns.incrementAndGet(); return List.of(); }), PURCHASING_ON,
                purchases(() -> { purchaseRuns.incrementAndGet(); return List.of(); }));

        scheduler.tickInvoices();
        scheduler.tickInvoices();
        scheduler.tickPurchasing();

        assertThat(invoiceRuns).hasValue(2);
        assertThat(purchaseRuns).hasValue(1);
    }

    @Test
    void cadencesAreCheckedAtStartup() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new SyncProperties(15000, 500, 300000))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ODOO_SYNC_INTERVAL_MS");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new SyncProperties(15000, 15000, 0))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ODOO_PURCHASE_INTERVAL_MS");
    }

    @Test
    void aRunThatCannotStartIsRecordedNotThrown() {
        var scheduler = scheduler(ON, sync(() -> { throw new PrintFlowException("PrintFlow unreachable: GET /api/orders"); }));

        scheduler.tick();   // must not throw: the next run will retry

        assertThat(scheduler.lastReport().runError()).contains("PrintFlow unreachable");
        assertThat(scheduler.createdSinceStart()).isZero();
    }
}
