package com.printflow.odooconnector.odoo;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection settings of the Odoo side, bound from the {@code odoo.*} keys (env ODOO_*).
 * Fails fast at startup when the connector is enabled but not configured, instead of failing at the first sync.
 */
@ConfigurationProperties("odoo")
public record OdooProperties(boolean enabled, String url, String db, String login, String password) {

    public OdooProperties {
        if (enabled) {
            require(url, "ODOO_URL");
            require(db, "ODOO_DB_NAME");
            require(login, "ODOO_CONNECTOR_LOGIN");
            require(password, "ODOO_CONNECTOR_PASSWORD");
        }
    }

    private static void require(String value, String env) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(env + " must be set when ODOO_ENABLED=true");
        }
    }

    /** Never print the password, even in logs or toString(). */
    @Override
    public String toString() {
        return "OdooProperties[enabled=" + enabled + ", url=" + url + ", db=" + db + ", login=" + login + "]";
    }
}
