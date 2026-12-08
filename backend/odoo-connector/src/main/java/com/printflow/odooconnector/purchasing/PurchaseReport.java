package com.printflow.odooconnector.purchasing;

import java.time.Instant;
import java.util.List;

/**
 * What one F3 run did. Materials already requested are only counted; the others are listed (created, to do, failed).
 *
 * @param rfqCreated   requests for quotation created (one per vendor)
 * @param linesCreated materials asked for in those requests
 * @param runError     set when the run could not even start (inventory or Odoo unreachable): nothing was done
 */
public record PurchaseReport(Instant startedAt, long durationMs, int alerts, int rfqCreated, int linesCreated,
                             int alreadyRequested, int noSupplier, int failed, List<ReplenishmentResult> details, String runError) {

    public static PurchaseReport of(Instant startedAt, long durationMs, List<ReplenishmentResult> results) {
        int lines = 0, already = 0, noSupplier = 0, failed = 0;
        for (ReplenishmentResult r : results) {
            switch (r.status()) {
                case RFQ_CREATED -> lines++;
                case ALREADY_REQUESTED -> already++;
                case NO_SUPPLIER -> noSupplier++;
                case FAILED -> failed++;
            }
        }
        int rfqs = (int) results.stream().filter(r -> r.rfqId() != null).map(ReplenishmentResult::rfqId).distinct().count();
        List<ReplenishmentResult> details = results.stream()
                .filter(r -> r.status() != ReplenishmentResult.Status.ALREADY_REQUESTED || !r.warnings().isEmpty())
                .toList();
        return new PurchaseReport(startedAt, durationMs, results.size(), rfqs, lines, already, noSupplier, failed, details, null);
    }

    public static PurchaseReport error(Instant startedAt, long durationMs, String error) {
        return new PurchaseReport(startedAt, durationMs, 0, 0, 0, 0, 0, 0, List.of(), error);
    }
}
