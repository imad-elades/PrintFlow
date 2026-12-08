package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.invoicing.InvoiceSync;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.payment.PaymentSnapshot;
import com.printflow.odooconnector.purchasing.PurchaseReport;
import com.printflow.odooconnector.purchasing.PurchasingProperties;
import com.printflow.odooconnector.purchasing.Replenishment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs flows F1 (invoices), F2 (payment view) and F3 (stock alerts -> requests for quotation) periodically, only when
 * ODOO_ENABLED=true (CADRAGE P4); F3 can be turned off alone (ODOO_PURCHASE_ENABLED=false). Fixed delay: a run never
 * overlaps the previous one. Each flow is guarded on its own: one failing (PrintFlow or Odoo down) is recorded, never
 * thrown, never stops the other, and is retried on the next run; the last payment view is kept with its date.
 */
@Component
public class SyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(SyncScheduler.class);

    private final OdooProperties odoo;
    private final InvoiceSync invoices;
    private final PurchasingProperties purchasing;
    private final Replenishment replenishment;
    private final Clock clock;
    private final AtomicInteger createdSinceStart = new AtomicInteger();
    private final AtomicInteger rfqCreatedSinceStart = new AtomicInteger();
    private volatile SyncReport last;
    private volatile PaymentSnapshot payments;
    private volatile PurchaseReport lastPurchases;

    public SyncScheduler(OdooProperties odoo, InvoiceSync invoices, PurchasingProperties purchasing, Replenishment replenishment) {
        this.odoo = odoo;
        this.invoices = invoices;
        this.purchasing = purchasing;
        this.replenishment = replenishment;
        this.clock = Clock.systemUTC();
    }

    @Scheduled(initialDelayString = "${odoo.sync.initial-delay-ms:15000}", fixedDelayString = "${odoo.sync.interval-ms:60000}")
    public void tick() {
        if (odoo.enabled()) {
            runOnce();
            if (purchasing.enabled()) {
                runPurchasing();
            }
        }
    }

    /** True when F3 really runs: the connector and the purchasing flow are both on. */
    public boolean purchasingActive() {
        return odoo.enabled() && purchasing.enabled();
    }

    PurchaseReport runPurchasing() {
        Instant start = clock.instant();
        PurchaseReport report;
        try {
            var results = replenishment.run();   // first: arguments are evaluated left to right (duration)
            report = PurchaseReport.of(start, millisSince(start), results);
            rfqCreatedSinceStart.addAndGet(report.rfqCreated());
            if (report.rfqCreated() > 0 || report.failed() > 0) {
                log.info("Purchasing: {} stock alerts, {} requests for quotation created ({} materials), {} already requested,"
                                + " {} without vendor, {} failed", report.alerts(), report.rfqCreated(), report.linesCreated(),
                        report.alreadyRequested(), report.noSupplier(), report.failed());
            }
        } catch (RuntimeException e) {
            report = PurchaseReport.error(start, millisSince(start), e.getMessage());
            log.warn("Purchasing run skipped, will retry: {}", e.getMessage());
        }
        lastPurchases = report;
        return report;
    }

    SyncReport runOnce() {
        Instant start = clock.instant();
        SyncReport report;
        try {
            var outcome = invoices.syncDeliveredOrders();
            report = SyncReport.of(start, millisSince(start), outcome.results());
            payments = new PaymentSnapshot(clock.instant(), outcome.invoices());
            createdSinceStart.addAndGet(report.created());
            if (report.created() > 0 || report.failed() > 0) {
                log.info("Sync: {} delivered orders, {} invoices created, {} already invoiced, {} failed",
                        report.delivered(), report.created(), report.alreadyInvoiced(), report.failed());
            }
        } catch (RuntimeException e) {
            report = SyncReport.error(start, millisSince(start), e.getMessage());
            log.warn("Sync run skipped, will retry: {}", e.getMessage());
        }
        last = report;
        return report;
    }

    public SyncReport lastReport() { return last; }

    /** F3: what the last purchasing run did; null before the first one. */
    public PurchaseReport lastPurchases() { return lastPurchases; }

    public int rfqCreatedSinceStart() { return rfqCreatedSinceStart.get(); }

    /** F2: invoices of the delivered orders at the last successful run; null before the first one. */
    public PaymentSnapshot payments() { return payments; }

    public int createdSinceStart() { return createdSinceStart.get(); }

    private long millisSince(Instant start) { return clock.instant().toEpochMilli() - start.toEpochMilli(); }
}
