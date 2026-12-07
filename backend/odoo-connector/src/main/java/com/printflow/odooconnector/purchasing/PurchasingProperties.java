package com.printflow.odooconnector.purchasing;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Flow F3 rules (stock alerts -> draft requests for quotation in Odoo). Only active when ODOO_ENABLED=true too.
 *
 * @param enabled      ODOO_PURCHASE_ENABLED (default true): turn F3 off without touching invoicing
 * @param targetFactor ODOO_PURCHASE_TARGET_FACTOR (default 2): the proposed quantity brings the available stock back to
 *                     targetFactor x minimum threshold. A proposal only: the buyer adjusts the draft before sending it.
 */
@ConfigurationProperties("odoo.purchasing")
public record PurchasingProperties(boolean enabled, BigDecimal targetFactor) {

    public PurchasingProperties {
        if (targetFactor == null) targetFactor = BigDecimal.valueOf(2);
        if (targetFactor.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalStateException("ODOO_PURCHASE_TARGET_FACTOR must be at least 1 (got " + targetFactor + ")");
        }
    }
}
