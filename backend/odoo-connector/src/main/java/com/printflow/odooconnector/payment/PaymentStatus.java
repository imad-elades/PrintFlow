package com.printflow.odooconnector.payment;

/**
 * Flow F2: where an invoice stands, in words the team understands. Odoo owns payments (CADRAGE §3): this is only
 * a translation of two Odoo 17 fields of account.move, state and payment_state.
 */
public enum PaymentStatus {
    /** Created, not yet validated by the accountant: no legal number, nothing owed yet. */
    DRAFT,
    /** Validated (legal number), nothing paid. */
    UNPAID,
    /** Validated, part of it paid. */
    PARTIAL,
    /** Payment registered, waiting for the match with the bank statement. */
    IN_PAYMENT,
    /** Paid and matched. */
    PAID,
    /** Cancelled by a credit note. */
    REVERSED,
    /** Cancelled before being paid. */
    CANCELLED,
    /** A value this connector does not know (e.g. invoices migrated from an old Odoo): see the raw Odoo fields. */
    UNKNOWN;

    public static PaymentStatus of(String state, String paymentState) {
        if ("cancel".equals(state)) return CANCELLED;
        if ("draft".equals(state)) return DRAFT;
        if (!"posted".equals(state)) return UNKNOWN;
        return switch (paymentState == null ? "" : paymentState) {
            case "not_paid" -> UNPAID;
            case "partial" -> PARTIAL;
            case "in_payment" -> IN_PAYMENT;
            case "paid" -> PAID;
            case "reversed" -> REVERSED;
            default -> UNKNOWN;
        };
    }

    /** Money is still expected from the customer (the residual amount counts as outstanding). */
    public boolean awaitsPayment() {
        return this == UNPAID || this == PARTIAL;
    }
}
