package com.printflow.odooconnector.odoo;

import com.printflow.odooconnector.printflow.PrintFlowProperties;
import com.printflow.odooconnector.purchasing.PurchasingProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Says clearly at startup whether the connector will synchronise anything (CADRAGE P4: disabled by default),
 * and refuses to start when it is enabled with incomplete PrintFlow credentials (Odoo ones are checked by OdooProperties).
 */
@Component
public class OdooStartupReport {
    private static final Logger log = LoggerFactory.getLogger(OdooStartupReport.class);
    private final OdooProperties odoo;
    private final PrintFlowProperties printflow;
    private final PurchasingProperties purchasing;

    public OdooStartupReport(OdooProperties odoo, PrintFlowProperties printflow, PurchasingProperties purchasing) {
        this.odoo = odoo;
        this.printflow = printflow;
        this.purchasing = purchasing;
        if (odoo.enabled()) {
            printflow.auth().validate();
            String secret = printflow.auth().clientSecret();
            if (purchasing.enabled() && (secret == null || secret.isBlank())) {
                throw new IllegalStateException("SERVICE_CLIENT_SECRET must be set when ODOO_PURCHASE_ENABLED=true: stock alerts"
                        + " are read with the PrintFlow service account (ROLE_SERVICE). Set it, or ODOO_PURCHASE_ENABLED=false");
            }
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void report() {
        if (odoo.enabled()) {
            log.info("Odoo connector ENABLED -> {} (db={}, user={}); PrintFlow read as {}; purchasing (F3) {}",
                    odoo.url(), odoo.db(), odoo.login(), printflow.auth(),
                    purchasing.enabled() ? "ON, stock read with the service account" : "OFF (ODOO_PURCHASE_ENABLED=false)");
        } else {
            log.info("Odoo connector DISABLED (ODOO_ENABLED=false): nothing will be synchronised");
        }
    }
}
