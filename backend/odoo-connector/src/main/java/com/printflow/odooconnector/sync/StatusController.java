package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.invoicing.InvoicingProperties;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.printflow.PrintFlowProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GET /status: is the connector on, with which rules, and what did the last run do. No secret is ever shown.
 * Port bound to 127.0.0.1 in docker-compose.odoo.yml (local operator view).
 */
@RestController
public class StatusController {

    private final OdooProperties odoo;
    private final InvoicingProperties invoicing;
    private final PrintFlowProperties printflow;
    private final SyncScheduler scheduler;
    private final long intervalMs;

    public StatusController(OdooProperties odoo, InvoicingProperties invoicing, PrintFlowProperties printflow,
                            SyncScheduler scheduler, @Value("${odoo.sync.interval-ms:60000}") long intervalMs) {
        this.odoo = odoo;
        this.invoicing = invoicing;
        this.printflow = printflow;
        this.scheduler = scheduler;
        this.intervalMs = intervalMs;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("enabled", odoo.enabled());
        s.put("odoo", Map.of("url", String.valueOf(odoo.url()), "db", String.valueOf(odoo.db()), "user", String.valueOf(odoo.login())));
        s.put("printflowAuthMode", printflow.auth().mode());
        s.put("pricesIncludeTax", invoicing.pricesIncludeTax());
        s.put("autoPost", invoicing.autoPost());
        s.put("intervalSeconds", intervalMs / 1000);
        s.put("invoicesCreatedSinceStart", scheduler.createdSinceStart());
        s.put("lastRun", scheduler.lastReport());
        return s;
    }
}
