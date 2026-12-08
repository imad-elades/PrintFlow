package com.printflow.odooconnector.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Who may read the connector's own pages (/status, /invoices, /actuator/prometheus).
 *
 * @param auth ODOO_CONNECTOR_API_AUTH:
 *             <ul>
 *               <li>{@code none} (default): no login; the port is published on 127.0.0.1 only (local operator view);</li>
 *               <li>{@code jwt}: a PrintFlow Keycloak token is required, checked like every PrintFlow service
 *                   (signature, issuer, expiry, audience printflow-api). Use it before opening the port wider.</li>
 *             </ul>
 *             Any other value stops the start-up.
 */
@ConfigurationProperties("odoo.api")
public record ApiProperties(Mode auth) {

    public enum Mode { NONE, JWT }

    public ApiProperties {
        if (auth == null) auth = Mode.NONE;
    }
}
