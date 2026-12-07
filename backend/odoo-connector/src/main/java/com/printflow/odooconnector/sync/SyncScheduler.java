package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.invoicing.InvoiceSync;
import com.printflow.odooconnector.odoo.OdooProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs flow F1 periodically, only when ODOO_ENABLED=true (CADRAGE P4). Fixed delay: a run never overlaps the
 * previous one. A run that fails as a whole (PrintFlow or Odoo down) is recorded, never thrown: the next run retries.
 */
@Component
public class SyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(SyncScheduler.class);

    private final OdooProperties odoo;
    private final InvoiceSync invoices;
    private final Clock clock;
    private final AtomicInteger createdSinceStart = new AtomicInteger();
    private volatile SyncReport last;

    public SyncScheduler(OdooProperties odoo, InvoiceSync invoices) {
        this.odoo = odoo;
        this.invoices = invoices;
        this.clock = Clock.systemUTC();
    }

    @Scheduled(initialDelayString = "${odoo.sync.initial-delay-ms:15000}", fixedDelayString = "${odoo.sync.interval-ms:60000}")
    public void tick() {
        if (odoo.enabled()) {
            runOnce();
        }
    }

    SyncReport runOnce() {
        Instant start = clock.instant();
        SyncReport report;
        try {
            var results = invoices.syncDeliveredOrders();
            report = SyncReport.of(start, millisSince(start), results);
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

    public int createdSinceStart() { return createdSinceStart.get(); }

    private long millisSince(Instant start) { return clock.instant().toEpochMilli() - start.toEpochMilli(); }
}
