package com.printflow.odooconnector.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The invoices of the delivered PrintFlow orders, as read from Odoo at {@code readAt} (flow F2).
 * Kept when a later run fails, so the date tells how fresh it is.
 */
public record PaymentSnapshot(Instant readAt, List<InvoiceStatus> invoices) {

    /** Counts per status (every status listed, so the shape never changes) and the amount still to collect. */
    public record Summary(Instant readAt, int invoices, Map<PaymentStatus, Integer> byStatus, BigDecimal outstandingAmount) {}

    public Summary summary() {
        Map<PaymentStatus, Integer> byStatus = new LinkedHashMap<>();
        for (PaymentStatus s : PaymentStatus.values()) byStatus.put(s, 0);
        BigDecimal outstanding = BigDecimal.ZERO.setScale(2);
        for (InvoiceStatus i : invoices) {
            byStatus.merge(i.status(), 1, Integer::sum);
            if (i.status().awaitsPayment() && i.amountResidual() != null) outstanding = outstanding.add(i.amountResidual());
        }
        return new Summary(readAt, invoices.size(), byStatus, outstanding);
    }
}
