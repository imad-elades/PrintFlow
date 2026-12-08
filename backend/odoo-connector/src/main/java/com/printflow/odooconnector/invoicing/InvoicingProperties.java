package com.printflow.odooconnector.invoicing;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Invoicing rules (CADRAGE §7 Q1 and section 5).
 *
 * @param pricesIncludeTax false (default): PrintFlow prices are excluding VAT and Odoo adds 20 %;
 *                         true: they already include VAT (needs a tax-included 20 % sale tax in Odoo).
 * @param autoPost         false (default): invoices are created as drafts, the accountant validates them
 *                         (validation gives the legal number); true: the connector validates them itself.
 * @param paymentTermDays  default payment term given to a customer that has none in Odoo (30 = due 30 days after
 *                         the invoice date, 0 = immediate). The accountant's choice for a customer is never overwritten.
 */
@ConfigurationProperties("odoo.invoicing")
public record InvoicingProperties(boolean pricesIncludeTax, boolean autoPost, int paymentTermDays) {

    public InvoicingProperties {
        if (paymentTermDays < 0) {
            throw new IllegalStateException("ODOO_PAYMENT_TERM_DAYS must be 0 (immediate) or more, got " + paymentTermDays);
        }
    }
}
