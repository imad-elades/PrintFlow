package com.printflow.odooconnector;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Bridge PrintFlow (MES, ISA-95 level 3) -> Odoo (financial ERP, level 4).
 * Reads PrintFlow through its existing APIs only; the only system it writes to is Odoo.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class OdooConnectorApplication {
    public static void main(String[] args) { SpringApplication.run(OdooConnectorApplication.class, args); }
}
