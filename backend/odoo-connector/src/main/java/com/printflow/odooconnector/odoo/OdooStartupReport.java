package com.printflow.odooconnector.odoo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Says clearly at startup whether the connector will synchronise anything (CADRAGE P4: disabled by default). */
@Component
public class OdooStartupReport {
    private static final Logger log = LoggerFactory.getLogger(OdooStartupReport.class);
    private final OdooProperties odoo;

    public OdooStartupReport(OdooProperties odoo) { this.odoo = odoo; }

    @EventListener(ApplicationReadyEvent.class)
    public void report() {
        if (odoo.enabled()) {
            log.info("Odoo connector ENABLED -> {} (db={}, user={})", odoo.url(), odoo.db(), odoo.login());
        } else {
            log.info("Odoo connector DISABLED (ODOO_ENABLED=false): nothing will be synchronised");
        }
    }
}
