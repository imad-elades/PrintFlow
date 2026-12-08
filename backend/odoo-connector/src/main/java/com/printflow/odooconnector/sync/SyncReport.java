package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.invoicing.InvoiceResult;

import java.time.Instant;
import java.util.List;

/**
 * What one synchronisation run did. Only the orders worth a look are listed (created, failed, or with warnings);
 * already-invoiced ones are just counted.
 *
 * @param runError set when the run could not even start (PrintFlow or Odoo unreachable): nothing was done
 */
public record SyncReport(Instant startedAt, long durationMs, int delivered, int created, int alreadyInvoiced, int failed,
                         List<InvoiceResult> details, String runError) {

    static SyncReport of(Instant startedAt, long durationMs, List<InvoiceResult> results) {
        int created = 0, already = 0, failed = 0;
        for (InvoiceResult r : results) {
            switch (r.status()) {
                case CREATED -> created++;
                case ALREADY_INVOICED -> already++;
                case FAILED -> failed++;
            }
        }
        List<InvoiceResult> details = results.stream()
                .filter(r -> r.status() != InvoiceResult.Status.ALREADY_INVOICED || !r.warnings().isEmpty())
                .toList();
        return new SyncReport(startedAt, durationMs, results.size(), created, already, failed, details, null);
    }

    static SyncReport error(Instant startedAt, long durationMs, String error) {
        return new SyncReport(startedAt, durationMs, 0, 0, 0, 0, List.of(), error);
    }
}
