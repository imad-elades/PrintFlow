package com.printflow.odooconnector.odoo;

import com.printflow.odooconnector.printflow.PrintFlowProperties;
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

    public OdooStartupReport(OdooProperties odoo, PrintFlowProperties printflow) {
        this.odoo = odoo;
        this.printflow = printflow;
        if (odoo.enabled()) {
            printflow.auth().validate();
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void report() {
        if (odoo.enabled()) {
            log.info("Odoo connector ENABLED -> {} (db={}, user={}); PrintFlow read as {}",
                    odoo.url(), odoo.db(), odoo.login(), printflow.auth());
        } else {
            log.info("Odoo connector DISABLED (ODOO_ENABLED=false): nothing will be synchronised");
        }
    }
}
