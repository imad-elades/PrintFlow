package com.printflow.odooconnector.payment;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentStatusTest {

    /** Odoo 17 account.move: state + payment_state -> what the team reads. */
    @ParameterizedTest(name = "{0} / {1} -> {2}")
    @CsvSource(nullValues = "null", value = {
            "draft,  not_paid,         DRAFT",
            "posted, not_paid,         UNPAID",
            "posted, partial,          PARTIAL",
            "posted, in_payment,       IN_PAYMENT",
            "posted, paid,             PAID",
            "posted, reversed,         REVERSED",
            "cancel, not_paid,         CANCELLED",
            "posted, invoicing_legacy, UNKNOWN",
            "posted, null,             UNKNOWN",
            "null,   null,             UNKNOWN"})
    void translatesOdooStates(String state, String paymentState, PaymentStatus expected) {
        assertThat(PaymentStatus.of(state, paymentState)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"UNPAID, true", "PARTIAL, true", "DRAFT, false", "IN_PAYMENT, false", "PAID, false", "REVERSED, false", "CANCELLED, false"})
    void onlyValidatedUnpaidInvoicesAwaitPayment(PaymentStatus status, boolean awaits) {
        assertThat(status.awaitsPayment()).isEqualTo(awaits);
    }
}
