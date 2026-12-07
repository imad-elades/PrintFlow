package com.printflow.odooconnector.invoicing;

import java.math.BigDecimal;
import java.util.List;

/**
 * Outcome of invoicing one PrintFlow order.
 *
 * @param warnings non-blocking issues worth a human look (invalid ICE, amount mismatch...)
 */
public record InvoiceResult(String orderNumber, Status status, Integer invoiceId, String invoiceState,
                            BigDecimal amountUntaxed, BigDecimal amountTax, BigDecimal amountTotal,
                            List<String> warnings, String error) {

    public enum Status {
        /** A new invoice was created in Odoo. */
        CREATED,
        /** Odoo already had an invoice for this order (whatever its state, even cancelled): nothing done. */
        ALREADY_INVOICED,
        /** Could not invoice; retried on the next run. */
        FAILED
    }

    static InvoiceResult failed(String orderNumber, String error) {
        return new InvoiceResult(orderNumber, Status.FAILED, null, null, null, null, null, List.of(), error);
    }
}
