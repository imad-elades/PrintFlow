package com.printflow.odooconnector.invoicing;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Invoicing rules (CADRAGE §7 Q1 and section 5).
 *
 * @param pricesIncludeTax false (default): PrintFlow prices are excluding VAT and Odoo adds 20 %;
 *                         true: they already include VAT (needs a tax-included 20 % sale tax in Odoo).
 * @param autoPost         false (default): invoices are created as drafts, the accountant validates them
 *                         (validation gives the legal number); true: the connector validates them itself.
 */
@ConfigurationProperties("odoo.invoicing")
public record InvoicingProperties(boolean pricesIncludeTax, boolean autoPost) {}
