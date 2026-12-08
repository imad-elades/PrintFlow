package com.printflow.odooconnector.sync;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cadences of the synchronisation, in milliseconds (fixed delay: from the end of a run to the start of the next one).
 * F1/F2 and F3 have their own cadence: invoicing is what users wait for, purchasing follows stock that moves slowly.
 * Both run on the same single scheduler thread, so two runs never talk to Odoo at the same time.
 *
 * @param initialDelayMs     ODOO_SYNC_INITIAL_DELAY_MS: wait after start-up before the first runs
 * @param intervalMs         ODOO_SYNC_INTERVAL_MS: F1 invoices + F2 payment view
 * @param purchaseIntervalMs ODOO_PURCHASE_INTERVAL_MS: F3 stock alerts -> requests for quotation
 */
@ConfigurationProperties("odoo.sync")
public record SyncProperties(long initialDelayMs, long intervalMs, long purchaseIntervalMs) {

    public SyncProperties {
        if (initialDelayMs < 0) throw new IllegalStateException("ODOO_SYNC_INITIAL_DELAY_MS must be 0 or more, got " + initialDelayMs);
        if (intervalMs < 1000) throw new IllegalStateException("ODOO_SYNC_INTERVAL_MS must be at least 1000 (1 s), got " + intervalMs);
        if (purchaseIntervalMs < 1000) {
            throw new IllegalStateException("ODOO_PURCHASE_INTERVAL_MS must be at least 1000 (1 s), got " + purchaseIntervalMs);
        }
    }
}
