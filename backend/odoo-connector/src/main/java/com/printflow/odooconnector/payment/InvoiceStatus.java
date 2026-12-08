package com.printflow.odooconnector.payment;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The invoice of one PrintFlow order as Odoo sees it (flow F2). Read-only: nothing is written back to PrintFlow.
 *
 * @param invoiceNumber legal number given by Odoo on validation; null while the invoice is a draft (even if Odoo
 *                      already proposes one for the first invoice of a journal: it may still change)
 * @param odooState        raw account.move.state (draft / posted / cancel), kept for whoever checks in Odoo
 * @param odooPaymentState raw account.move.payment_state
 * @param amountResidual   what the customer still owes on this invoice
 */
public record InvoiceStatus(String orderNumber, int invoiceId, String invoiceNumber, PaymentStatus status,
                            String odooState, String odooPaymentState,
                            BigDecimal amountTotal, BigDecimal amountResidual, LocalDate dueDate) {
}
